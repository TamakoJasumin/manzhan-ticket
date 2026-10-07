package com.manzhan.domain.order.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端订单与支付错误码（号段 {@code 40201~40218}、{@code 40401~40405}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.4 逐条对齐。
 * {@code 40213} 在契约中承载两种触发条件（未传场次 / 票种与场次不匹配），
 * 对应两个枚举项；{@code 40402/40403} 属系统级失败（HTTP 500）。
 */
public enum COrderErrorCode implements ErrorCode {

    /** 对 CLOSED 订单发起支付 */
    ORDER_CLOSED(40201, "订单已关闭，无法支付"),

    /** 对 PAID 订单重复支付（BR-PAY-003） */
    ORDER_ALREADY_PAID(40202, "该订单已完成支付"),

    /** 对 REFUNDED 订单发起支付 */
    ORDER_ALREADY_REFUNDED(40204, "该订单已完成退款"),

    /** 非法状态流转（订单状态机不可逆） */
    ORDER_STATUS_NOT_ALLOWED(40205, "订单状态不支持该操作"),

    /** 按身份证限购超限，文案：…超出限购数量（限购 {0} 张）（BR-BUY-002） */
    LIMIT_PER_IDCARD_EXCEEDED(40211, "该证件号已购买过本场次门票，超出限购数量（限购 {0} 张）"),

    /** 每单上限超限，文案：单笔订单最多购买 {0} 张门票（BR-BUY-003） */
    LIMIT_PER_ORDER_EXCEEDED(40212, "单笔订单最多购买 {0} 张门票"),

    /** 按天购票未传 sessionId（BR-BUY-008） */
    SESSION_REQUIRED(40213, "请选择要购买的场次日期"),

    /** 票种与所选场次不匹配（BR-BUY-008） */
    SESSION_NOT_MATCH(40213, "所选票种不适用于该场次日期"),

    /** 票券未绑定入场人实名（BR-BUY-014） */
    REALNAME_MISSING(40214, "请为每张门票选择入场人实名信息"),

    /** 封禁用户下单（BR-BUY-015） */
    USER_TRADE_BANNED(40215, "账号已被限制交易，请联系客服"),

    /** 订单不存在 / 归属他人（BR-VAL-003） */
    ORDER_NOT_FOUND(40216, "订单不存在或无权访问"),

    /** 支付时已过 expire_time（BR-PAY-001） */
    ORDER_EXPIRED(40217, "订单已超时，请重新下单"),

    /** 命中 uk_ticket_identity 唯一约束（BR-BUY-002 / BR-RN-014） */
    DUPLICATE_IDENTITY(40218, "该证件在本场次已购买过同类门票，无法重复购买"),

    // ==================== 支付（404xx） ====================

    /** 支付前置校验失败（订单已关闭，同 40201 语义，走支付链路时返回） */
    PAY_PRECHECK_FAILED(40401, "订单已关闭，无法支付"),

    /** 微信回调验签不通过（HTTP 500 级告警，BR-PAY-004） */
    NOTIFY_VERIFY_FAILED(40402, "支付回调验签失败", 500),

    /** 回调金额 ≠ order.pay_amount（HTTP 500 级告警，BR-PAY-002） */
    PAY_AMOUNT_MISMATCH(40403, "支付金额不一致", 500),

    /** 微信统一下单 API 异常（TIC-010） */
    WX_PREPAY_FAILED(40404, "微信下单失败，请稍后重试"),

    /** 主动查单未终态（BR-PAY-006） */
    PAY_QUERY_PENDING(40405, "支付结果处理中，请稍后查看");

    private final int code;
    private final String message;
    private final int httpStatus;

    COrderErrorCode(int code, String message) {
        this(code, message, 200);
    }

    COrderErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }
}
