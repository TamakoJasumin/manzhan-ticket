package com.manzhan.domain.report.model;

import java.math.BigDecimal;

/**
 * DASH-03 TOP 票种排行条目（ADM-B03）。
 *
 * <p><b>数据源</b>：{@code order_item}（订单明细）中属于<b>已支付订单</b>的行，
 * 按 {@code ticket_type_id} 聚合。已支付订单口径与 {@code OrderService} 一致：
 * {@code PAID / REFUND_APPLYING / REFUNDED / COMPLETED}。
 *
 * <p><b>金额单位</b>：{@code salesAmount} 为「分」（Long → 序列化为字符串），
 * {@code salesAmountYuan} 为「元」（BigDecimal，2 位小数）。
 *
 * @param ticketTypeId    票种 ID
 * @param ticketTypeName  票种名称
 * @param ticketCategory  票种类别：NORMAL / VIP
 * @param price           票种单价（分，取 {@code ticket_type.price} 当前值）
 * @param soldQuantity    销量（售出张数 = SUM(order_item.quantity)）
 * @param salesAmount     销售额（分 = SUM(order_item.total_amount)）
 * @param salesAmountYuan 销售额（元，2 位小数）
 */
public record TopTicketTypeItem(Long ticketTypeId,
                                String ticketTypeName,
                                String ticketCategory,
                                Long price,
                                long soldQuantity,
                                Long salesAmount,
                                BigDecimal salesAmountYuan) {
}
