package com.manzhan.domain.order.model;

import java.util.List;

/**
 * 下单明细项（API-C-013 {@code items[]} 元素）。
 *
 * <p><b>★ 一人一票一证</b>（BR-BUY-014）：{@link #realnameIds()} 的<b>长度必须等于
 * {@link #quantity()}</b>。这不是「建议」而是硬约束 —— 票在出票时才知道要绑谁的实名，
 * 到支付成功才校验就晚了（那时钱已收）。
 *
 * @param ticketTypeId 票种 id
 * @param sessionId    场次 id（按天购票必填）
 * @param quantity     数量（1 ~ limit_per_order）
 * @param realnameIds  入场人实名 id 列表（长度 == quantity；同场次内不得重复）
 */
public record OrderCreateItem(
        Long ticketTypeId,
        Long sessionId,
        Integer quantity,
        List<Long> realnameIds) {
}