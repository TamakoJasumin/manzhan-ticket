package com.manzhan.api.admin.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.security.AdminPermissionChecker;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.ticket.model.VerifyRevokeApplyItem;
import com.manzhan.domain.ticket.service.VerifyRevokeApplyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 核销撤销申请（VER-04 的轻量通道，供核销员 H5 使用）。
 *
 * <p><b>为什么需要它</b>：BR-VER-011 规定核销员（VERIFIER）不持有
 * {@code adm:verify:revoke} —— 撤销仅 SUPER_ADMIN / OPERATOR。但现场误扫
 * 必须当场可处理。本控制器提供「核销员发起 → 超管/运营审批」的通道，
 * 审批通过时由 {@link VerifyRevokeApplyService} 同事务复用
 * {@code VerifyService.revoke} 执行。
 *
 * <p><b>权限点</b>：
 * <ul>
 *   <li>{@code adm:verify:revoke:apply} —— 发起申请（V2 新增，仅授 VERIFIER）；</li>
 *   <li>{@code adm:verify:revoke} —— 批准 / 驳回（既有，仅 SUPER_ADMIN / OPERATOR）。</li>
 * </ul>
 * 二者<b>刻意分离</b>：持有 apply 的不必然持有 revoke，这正是 BR-VER-011 的边界。
 *
 * <p><b>数据可见性（后端强制）</b>：无 {@code adm:verify:view:all} 时
 * 列表/详情<b>只能看自己发起的</b>申请，请求参数传什么都不生效 ——
 * 与 VER-03 的 {@code verifyAdminId} 同构。前端过滤只是体验优化。
 */
@RestController
@RequestMapping("/api/admin/verify/revoke-applies")
@Tag(name = "核销撤销申请", description = "核销员发起撤销申请，超管/运营审批后复用 VER-04 执行撤销")
public class VerifyRevokeApplyController {

    /** 查看<b>全部</b>申请的权限点；无此权限时强制只看自己发起的。 */
    private static final String PERM_VERIFY_VIEW_ALL = "adm:verify:view:all";

    private final VerifyRevokeApplyService applyService;
    private final AdminPermissionChecker admAuth;

    public VerifyRevokeApplyController(VerifyRevokeApplyService applyService,
                                       AdminPermissionChecker admAuth) {
        this.applyService = applyService;
        this.admAuth = admAuth;
    }

    /** 发起申请请求体。 */
    public record ApplyRequest(
            @NotNull(message = "请提供核销记录 ID") Long recordId,
            @NotBlank(message = "请填写撤销原因") String reason) {
    }

    /** 审批请求体（approve 的 opinion 可空；reject 必填，由 Service 校验）。 */
    public record AuditRequest(
            String opinion) {
    }

    /** 发起撤销申请（核销员）。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:verify:revoke:apply')")
    @OperationLog(module = "核销管理", action = "发起撤销申请", targetType = "verify_revoke_apply")
    @Operation(summary = "发起撤销核销申请",
            description = "reason 必填；同一核销记录同时只允许一条待审申请（40523）；"
                    + "撤销窗口由审批时校验，超窗口时申请照样可提、审批会被 40507 拒")
    public R<VerifyRevokeApplyItem> apply(@Valid @RequestBody ApplyRequest request,
                                          HttpServletRequest servletRequest) {
        var principal = SecurityUtils.currentPrincipal();
        VerifyRevokeApplyItem item = applyService.apply(
                principal.adminId(), principal.username(),
                request.recordId(), request.reason(), RequestUtils.clientIp(servletRequest));
        return R.ok(item);
    }

    /** 撤销申请列表。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:verify:view')")
    @Operation(summary = "撤销申请列表",
            description = "eventId/auditStatus 精确；无 adm:verify:view:all 时"
                    + "强制只看自己发起的（后端覆写 applicantId）")
    public R<PageResult<VerifyRevokeApplyItem>> list(
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) String auditStatus,
            @RequestParam(required = false) Long applicantId,
            PageQuery query) {
        Page<VerifyRevokeApplyItem> page = applyService.pageApplies(
                eventId, auditStatus, resolveApplicantId(applicantId),
                admAuth.has(PERM_VERIFY_VIEW_ALL), query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** 撤销申请详情。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:verify:view')")
    @Operation(summary = "撤销申请详情", description = "含申请原因、审批人与审批意见")
    public R<VerifyRevokeApplyItem> detail(@PathVariable Long id) {
        return R.ok(applyService.detail(id));
    }

    /** 批准撤销申请（超管/运营）—— 同事务执行撤销。 */
    @PostMapping("/{id}/approve")
    @PreAuthorize("@admAuth.has('adm:verify:revoke')")
    @OperationLog(module = "核销管理", action = "批准撤销申请", targetType = "verify_revoke_apply")
    @Operation(summary = "批准撤销申请",
            description = "复用 VER-04 的校验链与撤销逻辑；若已超 720 分钟窗口会抛 40507；"
                    + "ticket.used_count -1，USED 回 UNUSED；重复审批抛 40525")
    public R<VerifyRevokeApplyItem> approve(@PathVariable Long id,
                                            @Valid @RequestBody AuditRequest request,
                                            HttpServletRequest servletRequest) {
        var principal = SecurityUtils.currentPrincipal();
        VerifyRevokeApplyItem item = applyService.approve(
                principal.adminId(), principal.username(),
                id, request.opinion(), RequestUtils.clientIp(servletRequest));
        return R.ok(item);
    }

    /** 驳回撤销申请（超管/运营）—— opinion 必填。 */
    @PostMapping("/{id}/reject")
    @PreAuthorize("@admAuth.has('adm:verify:revoke')")
    @OperationLog(module = "核销管理", action = "驳回撤销申请", targetType = "verify_revoke_apply")
    @Operation(summary = "驳回撤销申请",
            description = "opinion 必填（40526）—— 核销员需要知道为什么被拒；"
                    + "驳回后可重新发起（新建 PENDING 行）")
    public R<VerifyRevokeApplyItem> reject(@PathVariable Long id,
                                           @Valid @RequestBody AuditRequest request,
                                           HttpServletRequest servletRequest) {
        var principal = SecurityUtils.currentPrincipal();
        VerifyRevokeApplyItem item = applyService.reject(
                principal.adminId(), principal.username(),
                id, request.opinion(), RequestUtils.clientIp(servletRequest));
        return R.ok(item);
    }

    /** 发起人概览（今日已发起 / 待审批数），供 H5 徽标。 */
    @GetMapping("/my-summary")
    @PreAuthorize("@admAuth.has('adm:verify:view')")
    @Operation(summary = "我的撤销申请概览", description = "今日已发起数与待审批数（当前登录人）")
    public R<Map<String, Object>> mySummary() {
        return R.ok(applyService.mySummary(SecurityUtils.currentAdminId()));
    }

    // ==================== 内部 ====================

    /**
     * 收敛 {@code applicantId} 过滤条件（与 {@code VerifyController.resolveVerifyAdminId} 同构）。
     *
     * <p>有 {@code adm:verify:view:all} → 原样返回前端传参（可查他人、可不传查全部）；
     * 无该权限 → <b>强制覆写</b>为当前登录人，请求里传什么都不影响结果。
     *
     * <p>用编程式 {@code @admAuth.has(...)} 而非 SpEL：本方法是内部步骤，
     * 与类上各 {@code @PreAuthorize} 复用同一个 {@link AdminPermissionChecker}，
     * 保证「超管通配符放行」只在一处实现。
     */
    private Long resolveApplicantId(Long requestedApplicantId) {
        if (admAuth.has(PERM_VERIFY_VIEW_ALL)) {
            return requestedApplicantId;
        }
        return SecurityUtils.currentAdminId();
    }
}
