package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * C 端取消订单结果（API-C-017）。
 *
 * @param orderId       订单 id
 * @param orderNo       订单号
 * @param status        变更后状态（CLOSED）
 * @param statusText    状态中文名
 * @param closeReason   关闭原因
 * @param closeTime     关闭时间
 * @param releasedQuantity 已释放的锁定库存数量（供前端说明「库存已退回」）
 */
public record OrderCancelView(
        Long orderId,
        String orderNo,
        String status,
        String statusText,
        String closeReason,
        LocalDateTime closeTime,
        int releasedQuantity) {
}