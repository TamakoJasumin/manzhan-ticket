package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * C 端支付状态查询结果（API-C-018 附带 / 主动查单兜底）。
 *
 * @param orderId       订单 id
 * @param orderNo       订单号
 * @param status        订单状态
 * @param statusText    状态中文名
 * @param payStatus     支付流水状态：PENDING / SUCCESS / FAIL / CLOSED / PARTIAL_REFUND / REFUNDED
 * @param paid          是否已支付成功（前端据此决定是否刷新票券）
 * @param paidAmount    实付金额（分）
 * @param payTime       支付时间
 * @param ticketCount   已出票数量
 * @param expireTime    支付截止时间
 * @param closeReason   关闭原因（已关闭时非空）
 * @param lastQueryTime 本次查询时间（主动查单时回填）
 */
public record PayStatusView(
        Long orderId,
        String orderNo,
        String status,
        String statusText,
        String payStatus,
        boolean paid,
        long paidAmount,
        LocalDateTime payTime,
        int ticketCount,
        LocalDateTime expireTime,
        String closeReason,
        LocalDateTime lastQueryTime) {
}