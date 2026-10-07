package com.manzhan.api.miniapp.dto.cart;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * API-C-009 加入购物车请求体。
 *
 * <p><b>{@code sessionId} 不标 {@code @NotNull}</b>：全场通用票（{@code EVENT_WIDE}）
 * 不需要场次，而「按天购票必须传场次」是<b>业务规则</b>（BR-BUY-008 → 40213），
 * 在 {@code CartService} 中按票种的 {@code session_bind_type} 判定，
 * 若在此处一刀切必填会把通用票用户挡在门外。
 *
 * <p>{@code quantity} 下界用 {@code @Min(1)}；上界（{@code limit_per_order}）依赖
 * 票种配置，由领域层校验（BR-BUY-004）。
 *
 * @param eventId      活动 ID
 * @param ticketTypeId 票种 ID
 * @param sessionId    场次 ID（按天购票必填，通用票可不传）
 * @param quantity     数量（≥ 1）
 */
public record CartAddRequest(
        @NotNull(message = "缺少活动") Long eventId,
        @NotNull(message = "缺少票种") Long ticketTypeId,
        Long sessionId,
        @NotNull(message = "缺少数量") @Min(value = 1, message = "数量必须大于 0") Integer quantity) {
}