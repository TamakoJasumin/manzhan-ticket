package com.manzhan.domain.order.model;

/**
 * 订单详情里的票券摘要（契约 API-C-016 {@code tickets[]}）。
 *
 * <p><b>刻意不含 {@code qrToken}</b>：订单详情页不需要出票二维码（二维码在
 * 「我的票券」页出）。把二维码塞进订单详情等于让任何一个能看订单的人
 * （含分享订单号给客服的场景）拿到可核销凭证。
 *
 * @param ticketId     票券 ID
 * @param ticketNo     票券码
 * @param status       票券状态
 * @param statusText   状态中文名
 * @param realnameMask 持票人姓名脱敏
 * @param entryLimit   入场次数上限
 * @param usedCount    已入场次数
 */
public record OrderTicketSummary(
        Long ticketId,
        String ticketNo,
        String status,
        String statusText,
        String realnameMask,
        int entryLimit,
        int usedCount) {
}
