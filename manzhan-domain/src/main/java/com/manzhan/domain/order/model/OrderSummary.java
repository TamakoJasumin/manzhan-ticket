package com.manzhan.domain.order.model;

/**
 * C 端订单状态统计（契约 API-C-015）。
 *
 * <p><b>⚠️ 本视图的分组口径与 {@code order.status} 的六值<b>不是</b>一一对应</b>，
 * 而是按前端 Tab 归并。<b>权威定义在 {@link OrderTab}</b>（Tab → 状态组的唯一事实源）：
 * <pre>
 *   待支付 Tab   = PENDING_PAY
 *   处理中 Tab   = PAID
 *   已完成 Tab   = CLOSED + COMPLETED
 *   售后 Tab     = REFUND_APPLYING + REFUNDED
 * </pre>
 * 之所以由服务端归并而不让前端自己加：前端若把六值硬编码成六组 Tab，
 * 运营新增一个中间态时前端不会跟着改，必然出现「新状态订单谁也看不到」。
 *
 * <p>本视图与订单列表（{@code OrderQueryService#pageOrders}）<b>共用同一份
 * {@link OrderTab}</b>，这是「角标与列表同源」的结构保证 —— 两者不可能再出现
 * 「角标 4、列表空」这类漂移。新增状态时<b>只需改 {@link OrderTab} 一处</b>。
 *
 * @param allCount          全部订单数
 * @param pendingPayCount   待支付
 * @param processingCount   处理中（PAID）
 * @param completedCount    已完成（CLOSED + COMPLETED）
 * @param afterSaleCount    售后（REFUND_APPLYING + REFUNDED）
 */
public record OrderSummary(
        long allCount,
        long pendingPayCount,
        long processingCount,
        long completedCount,
        long afterSaleCount) {
}
