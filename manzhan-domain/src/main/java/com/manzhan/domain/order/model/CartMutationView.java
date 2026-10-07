package com.manzhan.domain.order.model;

/**
 * 购物车操作结果（API-C-009 加购 / 011 改数量 / 012 删除，共用同一响应结构）。
 *
 * <p>三个接口的 {@code data} 字段完全一致（契约），故共用一个视图而不是各建一个。
 *
 * @param cartId           购物车 id
 * @param cartItemId       本次操作的明细 id（删除场景为被删项 id）
 * @param itemCount        操作后车内明细行数
 * @param totalQuantity    操作后车内票券总数量（含未勾选）
 * @param selectedQuantity 操作后已勾选数量
 */
public record CartMutationView(
        Long cartId,
        Long cartItemId,
        long itemCount,
        long totalQuantity,
        long selectedQuantity) {
}