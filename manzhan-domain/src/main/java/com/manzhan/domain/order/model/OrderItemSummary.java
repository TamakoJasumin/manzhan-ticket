package com.manzhan.domain.order.model;

/**
 * 订单列表里的明细摘要（契约 API-C-014 {@code itemSummary[]}）。
 *
 * <p><b>为什么要单独一个摘要结构</b>：列表页展示「单日普通票 x2 / VIP 双日票 x1」即可，
 * 不需要单价、小计、退款数等结算字段。全量 {@code OrderItemView} 会让列表响应
 * 体积翻数倍，而小程序首屏最在意的是包大小。
 *
 * @param ticketTypeName 票种名快照
 * @param sessionName    场次名快照（通用票为 null）
 * @param quantity       数量
 */
public record OrderItemSummary(String ticketTypeName, String sessionName, int quantity) {
}
