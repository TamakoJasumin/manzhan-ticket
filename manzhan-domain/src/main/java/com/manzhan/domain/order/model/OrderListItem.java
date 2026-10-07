package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端订单列表项（API-C-014 {@code list[]} 元素）。
 *
 * @param orderId       订单 id
 * @param orderNo       订单号
 * @param eventId       活动 id
 * @param eventTitle    活动标题
 * @param eventCoverUrl 活动封面
 * @param status        订单状态
 * @param statusText    状态中文名（前端 Tab 与文案直接用，避免两端各写一份映射）
 * @param totalAmount   订单总额（分）
 * @param discountAmount 优惠金额（分；本期营销券未启用，恒为 0）
 * @param payAmount     应付金额（分）
 * @param paidAmount    实付金额（分）
 * @param itemCount     票券总数量
 * @param ticketCount   已出票数量
 * @param payTime       支付时间
 * @param expireTime    支付截止时间
 * @param createdAt     下单时间
 */
public record OrderListItem(
        Long orderId,
        String orderNo,
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        String status,
        String statusText,
        long totalAmount,
        long discountAmount,
        long payAmount,
        long paidAmount,
        long refundedAmount,
        int itemCount,
        int ticketCount,
        LocalDateTime payTime,
        LocalDateTime expireTime,
        LocalDateTime createdAt,
        List<OrderItemSummary> itemSummary,
        List<OrderAction> actions) {
}