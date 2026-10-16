package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.order.RefundReviewRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.service.RefundReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 退款审批（契约 §5.6 REF-01 ~ REF-06，ADM-E04，★ 全链路人工审批）。
 *
 * <p>审批推进到 APPROVED / REJECTED；APPROVED 之后的微信退款执行（REFUNDING→REFUNDED）
 * 由 wxpay 集成落地后的支付模块驱动。REF-05 retry 待 wxpay 集成；REF-06 fail-terminate 已落地。
 */
@RestController
@RequestMapping("/api/admin/refund")
@Tag(name = "退款审批", description = "退款待办列表、初审、复核、失败终止")
public class RefundController {

    private final RefundReviewService refundReviewService;

    public RefundController(RefundReviewService refundReviewService) {
        this.refundReviewService = refundReviewService;
    }

    /** REF-01 退款待办列表。 */
    @GetMapping("/list")
    @PreAuthorize("@admAuth.has('adm:refund:view')")
    @Operation(summary = "退款待办列表", description = "todoType：FIRST_REVIEW 待初审 / FINAL_REVIEW 待复核 / RETRY / FAILED；或 status 逗号分隔")
    public R<PageResult<RefundApply>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String todoType,
            @RequestParam(required = false) String orderNo,
            @RequestParam(required = false) Long eventId,
            @RequestParam(required = false) Long userId,
            PageQuery query) {
        var page = refundReviewService.pageRefunds(status, todoType, orderNo, eventId, userId, query);
        return R.ok(PageResult.of(page.getRecords(), page.getTotal(),
                page.getCurrent(), page.getSize()));
    }

    /** REF-02 退款申请详情。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:refund:view')")
    @Operation(summary = "退款申请详情")
    public R<RefundApply> detail(@PathVariable Long id) {
        return R.ok(refundReviewService.requireRefund(id));
    }

    /** REF-03 初审（客服/运营）。 */
    @PostMapping("/{id}/first-review")
    @PreAuthorize("@admAuth.has('adm:refund:first-review')")
    @OperationLog(module = "退款审批", action = "退款初审", targetType = "refund_apply")
    @Operation(summary = "退款初审", description = "APPLIED → FIRST_APPROVED / REJECTED；驳回意见必填；分布式锁防双批")
    public R<Map<String, Object>> firstReview(@PathVariable Long id,
                                              @Valid @RequestBody RefundReviewRequest request) {
        RefundApply refund = refundReviewService.firstReview(
                SecurityUtils.currentPrincipal().adminId(), id,
                request.approved(), request.opinion());
        return R.ok(result(refund));
    }

    /** REF-04 复核（财务）。 */
    @PostMapping("/{id}/final-review")
    @PreAuthorize("@admAuth.has('adm:refund:final-review')")
    @OperationLog(module = "退款审批", action = "退款复核", targetType = "refund_apply")
    @Operation(summary = "退款复核",
            description = "FIRST_APPROVED → APPROVED / REJECTED；通过后由支付模块执行微信退款；"
                    + "actualAmountYuan 可选，非空时按该金额退（校验 ≤ 可退余额），空 = 按申请金额全额退")
    public R<Map<String, Object>> finalReview(@PathVariable Long id,
                                              @Valid @RequestBody RefundReviewRequest request) {
        RefundApply refund = refundReviewService.finalReview(
                SecurityUtils.currentPrincipal().adminId(), id,
                request.approved(), request.opinion(), request.actualAmountYuan());
        return R.ok(result(refund));
    }

    /** REF-06 失败人工终止（FAILED → REJECTED，财务权限）。 */
    @PostMapping("/{id}/fail-terminate")
    @PreAuthorize("@admAuth.has('adm:refund:final-review')")
    @OperationLog(module = "退款审批", action = "退款失败人工终止", targetType = "refund_apply")
    @Operation(summary = "退款失败人工终止", description = "仅 FAILED；降级为 REJECTED 并留痕")
    public R<Map<String, Object>> failTerminate(@PathVariable Long id,
                                                @RequestParam(required = false) String opinion) {
        RefundApply refund = refundReviewService.failTerminate(
                SecurityUtils.currentPrincipal().adminId(), id, opinion);
        return R.ok(result(refund));
    }

    private Map<String, Object> result(RefundApply refund) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", refund.getId());
        m.put("refundNo", refund.getRefundNo());
        m.put("status", refund.getStatus());
        return m;
    }
}
