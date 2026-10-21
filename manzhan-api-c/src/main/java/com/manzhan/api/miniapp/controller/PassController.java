package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.pass.PassDetailVo;
import com.manzhan.api.miniapp.dto.pass.PassVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassDetailView;
import com.manzhan.domain.ticket.model.PassListItem;
import com.manzhan.domain.ticket.service.PassService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通行证查询接口（契约 §5.10 API-C-036 / API-C-037，均只读）。
 *
 * <p><b>★ 本类只读，且只剩「查我的证」两件事</b>：
 * <ul>
 *   <li>{@code POST /api/pass-applies}（API-C-038 自助申证）与
 *       {@code POST /api/pass-applies/{id}/resubmit}（API-C-110 退回重提）
 *       <b>2026-10-20 已删除</b> —— 理由：COSER / 官方摄影师改由「报名审核通过自动发证」，
 *       老志愿者观众证走 {@code POST /api/volunteer/pass-apply}，
 *       留下写接口等于给「绕过报名拿证」留后门；</li>
 *   <li>{@code GET /api/pass-applies}（API-C-039 我的申证记录）<b>2026-10-21 已删除</b> ——
 *       理由：申证记录页 {@code pages/pass/applies} 撤页，进度并入志愿者档案页
 *       {@code pages/volunteer/profile}，C 端唯一出口是
 *       {@code GET /api/volunteer/pass-applies}（同一领域方法
 *       {@code PassService#pageApplies}，passType 写死 VOLUNTEER）。
 *       通用版留着只会让人误以为系统仍有「通用申证」能力，而写入口早已不存在。</li>
 * </ul>
 *
 * <p><b>状态是独立三值</b>（UNUSED / EXPIRED / VOIDED），<b>没有 USED</b>：
 * 核验只累加 {@code verifyCount} 不改状态（BR-PASS-008）。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "通行证", description = "我的通行证 / 通行证详情（均只读）")
public class PassController {

    private final PassService passService;

    public PassController(PassService passService) {
        this.passService = passService;
    }

    /**
     * API-C-036：我的通行证列表。
     *
     * <p><b>Tab 对应</b>（契约）：全部 / 有效 {@code UNUSED} / 已失效
     * <b>{@code EXPIRED} 与 {@code VOIDED} 都归入</b>。
     * 因此传 {@code status=EXPIRED} 时<b>不包含</b> VOIDED 的证 ——
     * 两者都应显示在「已失效」Tab，故前端应分别请求或由领域层合并。
     */
    @GetMapping("/passes")
    @Operation(summary = "我的通行证列表",
            description = "status 为独立三值（UNUSED/EXPIRED/VOIDED，无 USED）；"
                    + "actions 仅在 qrAvailable 时含 VIEW_QR")
    public R<PageVo<PassVo>> list(@RequestParam(required = false) String eventId,
                                  @RequestParam(required = false) String type,
                                  @RequestParam(required = false) String status,
                                  PageQuery query) {
        Long userId = CSecurityUtils.currentUserId();
        var page = passService.pagePasses(userId, parseLong(eventId), type, status, query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(PassController::toVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    /** API-C-037：通行证详情（含核验二维码）。 */
    @GetMapping("/passes/{id}")
    @Operation(summary = "通行证详情",
            description = "含 qrToken；入场凭实体证，电子证仅供人证一致性核验；越权按 40906")
    public R<PassDetailVo> detail(@PathVariable Long id) {
        PassDetailView view = passService.detail(CSecurityUtils.currentUserId(), id);
        PassListItem p = view.listItem();
        return R.ok(new PassDetailVo(p.passId(), p.passNo(), view.qrToken(), view.qrVersion(),
                p.passType(), p.passTypeName(), p.eventId(), p.eventTitle(),
                p.eventStartTime(), p.eventEndTime(), p.venue(), p.orgName(),
                p.realnameMask(), p.validStart(), p.validEnd(), p.status(), p.statusText(),
                p.verifyCount(), view.firstVerifyTime(), view.lastVerifyTime(),
                view.revokeReason(), p.qrAvailable(), view.verifiedToday(),
                view.physicalPassNo(), view.entryCredentialNote()));
    }

    // ==================== 转换 ====================

    private static PassVo toVo(PassListItem p) {
        return new PassVo(p.passId(), p.passNo(), p.passType(), p.passTypeName(),
                p.eventId(), p.eventTitle(), p.eventCoverUrl(), p.orgName(), p.realnameMask(),
                p.validStart(), p.validEnd(), p.status(), p.statusText(), p.actions());
    }

    /** 事件 ID 的宽松解析（非数字时按「不筛选」处理，避免 40002 卡住前端）。 */
    private static Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
