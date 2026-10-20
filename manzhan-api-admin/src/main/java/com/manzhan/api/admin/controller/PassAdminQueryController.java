package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.dto.pass.PassCardView;
import com.manzhan.api.admin.service.PassCardService;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassAdminItem;
import com.manzhan.domain.ticket.service.PassAdminQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 通行证发放记录（V7 新增，只读）。
 *
 * <p><b>与 {@link PassApplyAdminController} 的分工</b>：
 * <ul>
 *   <li>申证审核台（{@code /pass-applies}）：回答「还有谁在等我审」——
 *       只覆盖 {@code VOLUNTEER}；</li>
 *   <li>本控制器（{@code /passes}）：回答「谁手里有证」—— 覆盖全部八类、三种来源。
 *       报名直发的 COSER / 摄影师 / 执勤志愿者证只在这里能看到。</li>
 * </ul>
 *
 * <p>路径用复数 {@code /passes} 与 C 端 {@code GET /api/passes} 对齐；
 * 管理端另有一个单数 {@code /api/admin/pass/scan}（现场扫码核验），
 * 两者语义不同（列表查询 vs 单码核验），刻意不复用同一前缀。
 */
@RestController
@RequestMapping("/api/admin/passes")
@Tag(name = "通行证发放记录", description = "全部通行证的分页查询（含报名直发与主办方直发）")
public class PassAdminQueryController {

    private final PassAdminQueryService passAdminQueryService;
    private final PassCardService passCardService;

    public PassAdminQueryController(PassAdminQueryService passAdminQueryService,
                                    PassCardService passCardService) {
        this.passAdminQueryService = passAdminQueryService;
        this.passCardService = passCardService;
    }

    /**
     * 发放记录分页。
     *
     * @param eventId 活动（可空）
     * @param type    类型（可空，八值之一）
     * @param status  状态（可空，三值之一）
     * @param keyword 证号 或 持证人姓名脱敏（可空，二者模糊匹配）
     */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:pass:list')")
    @Operation(summary = "通行证发放记录",
            description = "eventId/type/status 精确、证号或姓名模糊；含 source（申证/报名/直发）与实体证号")
    public R<PageResult<PassAdminItem>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            PageQuery query) {
        Page<PassAdminItem> page = passAdminQueryService.pagePasses(
                eventId, type, status, keyword, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 批量制卡请求体。 */
    public record CardBatchRequest(
            @NotNull(message = "请至少选择 1 张通行证") List<Long> ids) {
    }

    /**
     * 单张制卡（返回卡面数据 + 二维码 PNG 的 Base64）。
     *
     * <p>权限沿用 {@code adm:pass:list}：打印是**只读**动作，不改库、不发码
     * （二维码内容就是发证时签好的 {@code qr_token}），不需要额外的写权限。
     */
    @GetMapping("/{id}/card")
    @PreAuthorize("@admAuth.has('adm:pass:list')")
    @Operation(summary = "单张制卡",
            description = "返回卡面物料与二维码 PNG（Base64）；已作废的证拒绝打印")
    public R<PassCardView> card(@PathVariable Long id) {
        return R.ok(passCardService.cardOf(id));
    }

    /**
     * 批量制卡（选中若干张证一次打印）。
     *
     * <p>上限 100 张；按入参顺序返回，保证打印页顺序与勾选顺序一致。
     */
    @PostMapping("/cards")
    @PreAuthorize("@admAuth.has('adm:pass:list')")
    @Operation(summary = "批量制卡",
            description = "按选中顺序返回卡面物料；单次上限 100 张，已作废的证整批拒绝")
    public R<List<PassCardView>> cards(@Valid @RequestBody CardBatchRequest request) {
        return R.ok(passCardService.cardsOf(request.ids()));
    }
}
