package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;

/**
 * API-C-017 取消订单响应（契约字段）。
 *
 * @param orderId     订单 ID
 * @param status      固定 CLOSED
 * @param closeTime   关闭时间
 * @param closeReason 关闭原因
 */
public record OrderCancelVo(
        Long orderId,
        String status,
        LocalDateTime closeTime,
        String closeReason) {
}
