package com.manzhan.domain.order.model;

/**
 * C 端订单可用操作（契约 API-C-014 {@code actions[]} / API-C-016 {@code actions[]}）。
 *
 * <p><b>由服务端下发而非前端按 status 推断</b>：可用操作是
 * 「状态 × 库存 × 实名 × 有效期」的<b>组合结果</b>（例：已过支付时限的
 * {@code PENDING_PAY} 订单虽然状态仍是待支付，但 PAY 按钮必须置灰），
 * 让前端自己推断必然出现「点了报错」的不一致。
 *
 * <p><b>用枚举而非裸字符串</b>：拼错一个 {@code "VIEW_TICKET"} 在响应里不会被编译发现，
 * 只能等联调时前端「按钮不显示」才定位。
 */
public enum OrderAction {

    /** 去支付（仅 {@code PENDING_PAY} 且未过支付时限） */
    PAY,

    /** 取消订单（仅 {@code PENDING_PAY}） */
    CANCEL,

    /** 申请退票（仅 {@code PAID}） */
    REFUND,

    /** 查看票券（已出票数量 &gt; 0） */
    VIEW_TICKET
}
