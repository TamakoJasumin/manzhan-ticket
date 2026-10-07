package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端下单结果（API-C-013 {@code data}）。
 *
 * @param orderId        订单 id
 * @param orderNo        订单号（展示 + 微信商户订单号）
 * @param status         固定 PENDING_PAY
 * @param totalAmount    订单总额（分）
 * @param discountAmount 优惠金额（分；本期营销券未启用，恒为 0）
 * @param payAmount      应付金额（分）
 * @param itemCount      票券总数量
 * @param expireTime     支付截止时间（下单 + pay_timeout_minutes = 15 分钟）
 * @param items          明细快照
 */
public record OrderCreateView(
        Long orderId,
        String orderNo,
        String status,
        long totalAmount,
        long discountAmount,
        long payAmount,
        int itemCount,
        LocalDateTime expireTime,
        List<OrderItemView> items) {
}