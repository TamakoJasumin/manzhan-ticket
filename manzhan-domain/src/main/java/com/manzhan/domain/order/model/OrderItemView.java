package com.manzhan.domain.order.model;

/**
 * 订单明细视图（API-C-013 / 016 / 017 共用同一 {@code items[]} 结构）。
 *
 * @param orderItemId    明细 id
 * @param ticketTypeId   票种 id
 * @param ticketTypeName 票种名快照
 * @param sessionId      场次 id
 * @param sessionName    场次名快照
 * @param ticketCategory 票种类别快照
 * @param unitPrice      单价快照（分）
 * @param quantity       数量
 * @param totalAmount    小计（分）
 * @param ticketCount    已出票数
 * @param refundQuantity 已退款数量
 * @param entryLimitSnapshot 入场次数上限快照（出票时写入 ticket.entry_limit）
 */
public record OrderItemView(
        Long orderItemId,
        Long ticketTypeId,
        String ticketTypeName,
        Long sessionId,
        String sessionName,
        String ticketCategory,
        long unitPrice,
        int quantity,
        long totalAmount,
        int ticketCount,
        int refundQuantity,
        Integer entryLimitSnapshot) {
}