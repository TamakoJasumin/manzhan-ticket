package com.manzhan.api.miniapp.dto.order;

/**
 * API-C-016 订单票券摘要（<b>不含 qrToken</b>）。
 *
 * @param ticketId     票券 ID
 * @param ticketNo     票券码
 * @param status       票券状态
 * @param statusText   状态中文名
 * @param realnameMask 持票人姓名脱敏
 * @param entryLimit   入场次数上限
 * @param usedCount    已入场次数
 */
public record OrderTicketVo(
        Long ticketId,
        String ticketNo,
        String status,
        String statusText,
        String realnameMask,
        int entryLimit,
        int usedCount) {
}
