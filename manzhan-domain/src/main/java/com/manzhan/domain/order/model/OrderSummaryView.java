package com.manzhan.domain.order.model;

/**
 * C 端订单状态统计（API-C-015）。
 *
 * <p>六个计数与 {@code order.status} 六值一一对应；
 * {@code all} 为总数，供前端算「共 N 笔」。
 *
 * @param all             全部订单数
 * @param pendingPay      待支付
 * @param paid            已支付（含退款中 / 已退款 / 已完成，口径见服务注释）
 * @param closed          已关闭
 * @param refundApplying  退款处理中
 * @param refunded        已退款
 * @param completed       已完成
 */
public record OrderSummaryView(
        long all,
        long pendingPay,
        long paid,
        long closed,
        long refundApplying,
        long refunded,
        long completed) {
}