package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-013 创建订单响应（契约字段）。
 *
 * @param orderId        订单 ID
 * @param orderNo        订单号（展示 + 微信商户订单号）
 * @param status         固定 PENDING_PAY
 * @param totalAmount    订单总额（分）
 * @param discountAmount 优惠金额（分；未用券为 0）
 * @param payAmount      应付金额（分）
 * @param itemCount      票券总数量
 * @param expireTime     支付截止时间（下单 + 15 分钟）
 * @param items          明细
 */
public record OrderVo(
        Long orderId,
        String orderNo,
        String status,
        long totalAmount,
        long discountAmount,
        long payAmount,
        int itemCount,
        LocalDateTime expireTime,
        List<OrderItemVo> items) {
}
