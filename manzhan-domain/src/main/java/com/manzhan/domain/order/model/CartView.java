package com.manzhan.domain.order.model;

import java.util.List;

/**
 * C 端购物车视图（API-C-010）。
 *
 * @param cartId           购物车 id（无车时为 null，{@code items} 为空数组）
 * @param eventId          活动 id
 * @param eventTitle       活动标题
 * @param itemCount        明细行数
 * @param totalQuantity    总数量（含失效项）
 * @param selectedQuantity 已勾选数量
 * @param selectedAmount   已勾选小计（<b>分</b>；按<b>当前</b>单价算，非 priceSnapshot，
 *                         这样改价后用户看到的就是要付的钱）
 * @param invalidCount     失效项行数
 * @param items            明细数组（失效项也在内，前端置灰展示）
 */
public record CartView(
        Long cartId,
        Long eventId,
        String eventTitle,
        long itemCount,
        long totalQuantity,
        long selectedQuantity,
        long selectedAmount,
        long invalidCount,
        List<CartItemView> items) {

    /** 空车视图（用户尚未加购任何票种时返回，而非 404）。 */
    public static CartView empty(Long eventId, String eventTitle) {
        return new CartView(null, eventId, eventTitle, 0L, 0L, 0L, 0L, 0L, List.of());
    }
}