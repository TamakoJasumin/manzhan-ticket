package com.manzhan.domain.order.model;

/**
 * 加入购物车命令（API-C-009）。
 *
 * <p><b>加购只校验「库存 / 开售 / 活动状态 / 场次」，不校验实名与限购</b>
 * （契约 API-C-009 业务规则明示「允许先囤」）。实名与限购是<b>下单时</b>的关卡。
 *
 * @param eventId      活动 id
 * @param ticketTypeId 票种 id
 * @param sessionId    场次 id（按天购票必填）
 * @param quantity     数量（1 ~ ticket_type.limit_per_order）
 */
public record CartAddCommand(Long eventId, Long ticketTypeId, Long sessionId, Integer quantity) {
}