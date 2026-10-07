package com.manzhan.api.miniapp.dto.cart;

import java.util.List;

/**
 * API-C-010 购物车视图。
 *
 * <p><b>{@code selectedAmount} 按「当前单价 × 数量」算</b>，不用加购时的
 * {@code priceSnapshot}：结算时用户付的是现价，用快照会显示一个已经失效的金额。
 * 改价由 {@code CartItemVo#priceChanged} 单独提示。
 *
 * @param cartId           购物车 ID（无车时为 null）
 * @param eventId          活动 ID
 * @param eventTitle       活动标题
 * @param itemCount        明细行数
 * @param totalQuantity    总数量（含失效项）
 * @param selectedQuantity 已勾选数量
 * @param selectedAmount   已勾选小计（<b>分</b>）
 * @param invalidCount     失效项行数
 * @param items            明细数组（失效项也在内，前端置灰）
 */
public record CartViewVo(
        Long cartId,
        Long eventId,
        String eventTitle,
        long itemCount,
        long totalQuantity,
        long selectedQuantity,
        long selectedAmount,
        long invalidCount,
        List<CartItemVo> items) {
}