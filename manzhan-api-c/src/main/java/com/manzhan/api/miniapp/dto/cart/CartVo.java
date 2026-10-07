package com.manzhan.api.miniapp.dto.cart;

/**
 * API-C-009 / 011 / 012 共用的响应（契约三处字段完全一致）。
 *
 * @param cartId           购物车 ID
 * @param cartItemId       本次操作的明细 ID
 * @param itemCount        操作后车内明细行数
 * @param totalQuantity    操作后车内票券总数量（含未勾选）
 * @param selectedQuantity 操作后已勾选数量
 */
public record CartVo(
        Long cartId,
        Long cartItemId,
        long itemCount,
        long totalQuantity,
        long selectedQuantity) {
}