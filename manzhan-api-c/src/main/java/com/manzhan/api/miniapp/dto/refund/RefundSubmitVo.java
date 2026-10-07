package com.manzhan.api.miniapp.dto.refund;

import java.time.LocalDateTime;

/**
 * API-C-033 退票申请提交结果。
 *
 * @param refundApplyId 退款申请 ID
 * @param refundNo      退款单号
 * @param orderId       订单 ID
 * @param status        固定 APPLIED（待初审）
 * @param statusText    待初审
 * @param applyAmount   申请退款金额（分，按 BR-REF-014 分摊）
 * @param ticketCount   申请退款的票券数量
 * @param submitTime    提交时间
 * @param estimatedNote 进度说明
 */
public record RefundSubmitVo(
        Long refundApplyId,
        String refundNo,
        Long orderId,
        String status,
        String statusText,
        long applyAmount,
        int ticketCount,
        LocalDateTime submitTime,
        String estimatedNote) {
}
