package com.manzhan.api.miniapp.dto.order;

/**
 * API-C-014 订单明细摘要。
 *
 * @param ticketTypeName 票种名快照
 * @param sessionName    场次名快照
 * @param quantity       数量
 */
public record OrderItemSummaryVo(String ticketTypeName, String sessionName, int quantity) {
}
