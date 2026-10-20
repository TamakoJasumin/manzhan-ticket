package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.PageVo;
import com.manzhan.api.miniapp.dto.pass.PassApplyVo;
import com.manzhan.api.miniapp.dto.pass.PassDetailVo;
import com.manzhan.api.miniapp.dto.pass.PassVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.PassApplyListItem;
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
 * 通行证查询接口（契约 §5.10 API-C-036 / 037 / 039）。
 *
 * <p><b>★ 2026-10-20 起本类只读</b>：
 * <ul>
 *   <li>{@code POST /api/pass-applies}（API-C-038 自助申证）与
 *       {@code POST /api/pass-applies/{id}/resubmit}（API-C-110 退回重提）<b>已删除</b>；
 *   </li>
 *   <li>删除理由：COSER / 官方摄影师改由「报名审核通过自动发证」，
 *       老志愿者观众证走 {@code POST /api/volunteer/pass-apply}，
 *       C 端已无任何入口会调用这两个写接口 —— 留着等于给「绕过报名拿证」留后门；</li>
 *   <li>保留 {@code GET /api/pass-applies}：用户仍能查看申证记录与审核结果
 *       （历史数据 + VOLUNTEER 当前进度）。</li>
 * </ul>
 *
 * <p><b>状态是独立三值</b>（UNUSED / EXPIRED / VOIDED），<b>没有 USED</b>：
 * 核验只累加 {@code verifyCount} 不改状态（BR-PASS-008）。
 */
@RestController
@RequestMapping("/api")
@Tag(name = "通行证", description = "我的通行证 / 通行证详情 / 申证记录（均只读）")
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

    /**
     * API-C-039：我的通行证申请记录。
     *
     * <p>只读：新申请只可能来自 {@code POST /api/volunteer/pass-apply}（档案页逐届申证）。
     */
    @GetMapping("/pass-applies")
    @Operation(summary = "我的通行证申请记录",
            description = "auditStatus 可选；canResubmit 保留字段但 C 端已无重提入口")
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
