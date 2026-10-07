package com.manzhan.api.miniapp.dto.order;

/**
 * API-C-015 订单状态统计（四个 Tab 计数）。
 *
 * <p><b>字段名以 {@code Count} 结尾</b>（契约原文如此），
 * 与 domain 侧 {@code OrderSummary} 的字段名一致，便于逐条比对。
 *
 * @param allCount        全部订单数
 * @param pendingPayCount 待支付（PENDING_PAY）
 * @param processingCount 处理中（PAID）
 * @param completedCount  已完成（CLOSED + COMPLETED）
 * @param afterSaleCount  售后（REFUND_APPLYING + REFUNDED）
 */
public record OrderSummaryVo(
        long allCount,
        long pendingPayCount,
        long processingCount,
        long completedCount,
        long afterSaleCount) {
}
