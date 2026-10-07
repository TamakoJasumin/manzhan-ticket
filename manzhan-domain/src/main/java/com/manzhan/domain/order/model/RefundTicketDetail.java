package com.manzhan.domain.order.model;

/**
 * 退款票券明细（契约 API-C-035 {@code tickets[]}）。
 *
 * <p><b>{@code refundAmount} 是「这张票分摊到的退款额」</b>（BR-REF-014），
 * 而非该票单价 —— 有优惠时两者不等。前端展示「退多少」必须用这个字段，
 * 用单价会多报。
 *
 * @param ticketId      票券 ID
 * @param ticketNo      票券码
 * @param ticketTypeName 票种名
 * @param sessionName   场次名
 * @param refundAmount  该票分摊的退款额（分）
 */
public record RefundTicketDetail(
        Long ticketId,
        String ticketNo,
        String ticketTypeName,
        String sessionName,
        long refundAmount) {
}
