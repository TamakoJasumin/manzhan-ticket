package com.manzhan.domain.event.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端活动 / 票种 / 购物车 / 库存错误码（号段 {@code 41001~41012}、{@code 40301~40303}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.3 逐条对齐。
 */
public enum CEventErrorCode implements ErrorCode {

    /** 票种未开售，文案：该票种暂未开售，开售时间 {0}（BR-BUY-006） */
    NOT_ON_SALE_YET(41001, "该票种暂未开售，开售时间 {0}"),

    /** 活动已下架（BR-BUY-007） */
    EVENT_OFF_SHELF(41002, "该活动已下架，无法购买"),

    /** 超过 sale_end_time 或 status = OFF_SHELF（BR-BUY-006） */
    SALE_ENDED(41003, "该票种已停止售卖"),

    /** 活动已结束（BR-BUY-007） */
    EVENT_FINISHED(41004, "该活动已结束，无法购买"),

    /** 活动不存在 / 非 ON_SALE 且非本人历史订单 */
    EVENT_NOT_FOUND(41005, "该活动不存在或已下架"),

    /** 票种不存在 / status = DRAFT（ADM-D02） */
    TICKET_TYPE_NOT_FOUND(41006, "该票种不存在或不可售"),

    /** 场次容量已满（BR-BUY-009） */
    SESSION_SOLD_OUT(41007, "该场次门票已售罄"),

    /** 场次被停用（ADM-C04） */
    SESSION_DISABLED(41008, "该场次暂不可用"),

    /** 一单跨多活动（BR-BUY-013） */
    MULTI_EVENT_ORDER(41009, "不同活动的门票请分开下单"),

    /** 购物车项失效（BR-BUY-011） */
    CART_ITEM_INVALID(41010, "该票种已失效，无法结算"),

    /** 购物车全部失效（BR-BUY-011） */
    CART_ALL_INVALID(41011, "所选票种均已失效，请重新选择"),

    /** 购物车项不存在 / 归属他人（BR-VAL-003） */
    CART_ITEM_NOT_FOUND(41012, "购物车记录不存在"),

    /** 加购时可售库存为 0（BR-VAL-009） */
    STOCK_EMPTY(40301, "该票种已售罄"),

    /** Redis 预扣失败（BR-STK-001） */
    STOCK_NOT_ENOUGH(40302, "当前票种库存不足，请选择其他票种"),

    /** 部分项预扣失败自动移除，文案：{0} 库存不足，已自动移除，其余票种可继续下单（BR-BUY-012） */
    STOCK_PARTIAL_REMOVED(40303, "{0} 库存不足，已自动移除，其余票种可继续下单");

    private final int code;
    private final String message;

    CEventErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
