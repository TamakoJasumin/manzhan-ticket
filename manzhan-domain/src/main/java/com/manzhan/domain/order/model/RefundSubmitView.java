package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * C 端退票申请提交结果（API-C-033 {@code data}）。
 *
 * @param refundApplyId  退款申请 id
 * @param refundNo       退款单号
 * @param orderId        订单 id
 * @param status         固定 APPLIED（待初审）
 * @param statusText     待初审
 * @param applyAmount    申请退款金额（分，按 BR-REF-014 分摊）
 * @param ticketCount    申请退款的票券数量
 * @param submitTime     提交时间
 * @param estimatedNote  进度说明文案
 */
public record RefundSubmitView(
        Long refundApplyId,
        String refundNo,
        Long orderId,
        String status,
        String statusText,
        long applyAmount,
        int ticketCount,
        LocalDateTime submitTime,
        String estimatedNote) {

    /** 进度说明固定文案（契约示例）。 */
    public static final String ESTIMATED_NOTE = "申请已提交，客服将在 1-3 个工作日内审核";

    /** 由退款单构造（重复提交时返回既有申请单，口径一致）。 */
    public static RefundSubmitView of(com.manzhan.domain.order.entity.RefundApply apply,
                                      long applyAmount, int ticketCount) {
        return new RefundSubmitView(apply.getId(), apply.getRefundNo(), apply.getOrderId(),
                apply.getStatus(), "待初审", applyAmount, ticketCount,
                apply.getCreatedAt(), ESTIMATED_NOTE);
    }
}