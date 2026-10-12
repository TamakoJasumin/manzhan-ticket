package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.pass.PassApplyRequest;
import com.manzhan.api.miniapp.dto.pass.PassApplyVo;
import com.manzhan.api.miniapp.dto.pass.PassResubmitRequest;
import com.manzhan.api.miniapp.dto.pass.PassDetailVo;
import com.manzhan.api.miniapp.dto.pass.PassVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassApplyCommand;
import com.manzhan.domain.ticket.model.PassApplyListItem;
import com.manzhan.domain.ticket.model.PassDetailView;
import com.manzhan.domain.ticket.model.PassListItem;
import com.manzhan.domain.ticket.service.PassService;
import com.manzhan.domain.user.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通行证接口（契约 §5.10 API-C-036 ~ 039）。
 *
 * <p><b>★ 两套类型枚举（架构师交接第 2 条，最易写错处）</b>：
 * <ul>
 *   <li>本类的<b>列表 / 详情</b>（036/037）返回 {@code pass.type} —— <b>七值</b>；</li>
 *   <li><b>申请入口</b>（038）只接受两值（{@code COSER_FREE} /
 *       {@code OFFICIAL_PHOTOGRAPHER}），其余五类由主办方直接发放。</li>
 * </ul>
 *
 * <p><b>状态是独立三值</b>（UNUSED / EXPIRED / VOIDED），<b>没有 USED</b>：
 * 核验只累加 {@code verifyCount} 不改状态（BR-PASS-008）。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "通行证", description = "我的通行证 / 通行证详情 / 申请提交 / 申请列表")
public class PassController {

    private final PassService passService;
    private final UserAccountService userAccountService;

    public PassController(PassService passService, UserAccountService userAccountService) {
        this.passService = passService;
        this.userAccountService = userAccountService;
    }

    /**
     * API-C-036：我的通行证列表。
     *
     * <p><b>Tab 对应</b>（契约）：全部 / 待使用 {@code UNUSED} / 已失效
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
                view.revokeReason(), p.qrAvailable(), view.entryCredentialNote()));
    }

    /**
     * API-C-038：提交通行证申请（<b>需实名</b>；仅 INSERT PENDING 行）。
     *
     * <p>{@code passType} 的两值限制由 DTO 的 {@code @Pattern} 在<b>参数校验层</b>拦截；
     * 领域层另有一层校验（{@code PassApply.applyableType}），两者口径一致、互为兜底。
     */
    @PostMapping("/pass-applies")
    @Operation(summary = "提交通行证申请",
            description = "需实名；passType 仅 COSER_FREE / OFFICIAL_PHOTOGRAPHER；"
                    + "其余五类由主办方发放（40905）；仅创建申请，审核由管理端处理")
    public R<PassApplyVo> submit(@Valid @RequestBody PassApplyRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.requireRealnameVerified(userId);
        PassApplyListItem view = passService.submitApply(userId, new PassApplyCommand(
                request.eventId(), request.passType(), request.realnameId(),
                request.orgName(), request.contactPhone(), request.formData(),
                request.materials() == null ? null : request.materials().stream()
                        .map(m -> new PassApplyCommand.PassMaterialCommand(m.materialType(),
                                m.materialName(), m.fileUrl(), m.fileName(), m.fileSize(),
                                m.fileType(), m.sort()))
                        .toList()));
        return R.ok(toApplyVo(view));
    }

    /** API-C-039：我的通行证申请列表。 */
    @GetMapping("/pass-applies")
    @Operation(summary = "我的通行证申请列表",
            description = "auditStatus 可选；canResubmit 仅 RETURNED 且未超 3 次为 true")
    public R<PageVo<PassApplyVo>> myApplies(@RequestParam(required = false) String auditStatus,
                                            @RequestParam(required = false) String passType,
                                            PageQuery query) {
        var page = passService.pageApplies(CSecurityUtils.currentUserId(), auditStatus,
                passType, query);
        return R.ok(PageVo.of(page.getRecords().stream()
                .map(PassController::toApplyVo).toList(),
                page.getTotal(), page.getCurrent(), page.getSize()));
    }

    // ==================== 转换 ====================

    private static PassVo toVo(PassListItem p) {
        return new PassVo(p.passId(), p.passNo(), p.passType(), p.passTypeName(),
                p.eventId(), p.eventTitle(), p.eventCoverUrl(), p.orgName(), p.realnameMask(),
                p.validStart(), p.validEnd(), p.status(), p.statusText(), p.actions());
    }

    /**
     * API-C-110：通行证申请退回后重新提交（契约 §6）。
     *
     * <p>只有 {@code RETURNED} 能重提，且受 {@code pass.max_resubmit} 次数限制；
     * 判定全在领域层 {@link PassService#resubmit}，本类不做前置校验。
     */
    @PostMapping("/pass-applies/{id}/resubmit")
    @Operation(summary = "重新提交通行证申请",
            description = "仅 RETURNED 可重提；超次数上限返回 40913；非 RETURNED 返回 40912")
    public R<PassApplyVo> resubmit(@PathVariable Long id,
                                   @Valid @RequestBody PassResubmitRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(toApplyVo(passService.resubmit(userId, id, request.formData())));
    }

    private static PassApplyVo toApplyVo(PassApplyListItem a) {
        return new PassApplyVo(a.passApplyId(), a.applyNo(), a.passType(), a.passTypeName(),
                a.eventId(), a.eventTitle(), a.auditStatus(), a.auditStatusText(),
                a.auditOpinion(), a.returnCount(), a.canResubmit(), a.passId(),
                a.auditTime(), a.submitTime());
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
