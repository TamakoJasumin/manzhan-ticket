package com.manzhan.api.miniapp.dto.order;

/**
 * 订单明细（契约 API-C-013 创建响应 / API-C-016 详情 共用）。
 *
 * @param orderItemId       明细 ID
 * @param ticketTypeId      票种 ID
 * @param ticketTypeName    票种名快照
 * @param sessionId         场次 ID
 * @param sessionName       场次名快照
 * @param ticketCategory    票种类别快照
 * @param unitPrice         单价快照（分）
 * @param quantity          数量
 * @param totalAmount       小计（分）
 * @param ticketCount       已出票数
 * @param refundQuantity    已退款数量
 * @param entryLimitSnapshot 入场次数上限快照
 */
public record OrderItemVo(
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
