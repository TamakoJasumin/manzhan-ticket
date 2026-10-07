package com.manzhan.domain.order.model;

/**
 * C 端购物车明细（API-C-010 {@code items[]} 元素）。
 *
 * <p><b>{@code priceSnapshot} 与 {@code unitPrice} 并列返回</b>，二者不等时
 * {@code priceChanged = true}，前端提示「价格已变动」；结算一律按 {@code unitPrice}
 * （当前价）计算，避免用过期快照成交。
 *
 * @param cartItemId     明细 id
 * @param ticketTypeId   票种 id
 * @param ticketTypeName 票种名快照
 * @param sessionId      场次 id
 * @param sessionName    场次名快照
 * @param ticketCategory 票种类别
 * @param unitPrice      当前单价（分）
 * @param priceSnapshot  加购时单价快照（分）
 * @param priceChanged   价格是否变动
 * @param quantity       数量
 * @param selected       是否勾选
 * @param status         VALID / INVALID
 * @param invalidReason  失效原因（INVALID 时非空）
 * @param availableStock 可售库存
 * @param entryLimit     入场次数上限
 * @param limitPerOrder  每单上限（默认 6）
 */
public record CartItemView(
        Long cartItemId,
        Long ticketTypeId,
        String ticketTypeName,
        Long sessionId,
        String sessionName,
        String ticketCategory,
        long unitPrice,
        long priceSnapshot,
        boolean priceChanged,
        int quantity,
        boolean selected,
        String status,
        String invalidReason,
        int availableStock,
        Integer entryLimit,
        Integer limitPerOrder) {
}