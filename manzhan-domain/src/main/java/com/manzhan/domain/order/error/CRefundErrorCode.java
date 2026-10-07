package com.manzhan.domain.order.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端退款申请错误码（号段 {@code 40601~40608}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.5 逐条对齐。
 * C 端退款仅 INSERT（{@code APPLIED} 初始行），后续流转全部由管理端负责
 * （ARCHITECTURE-C-EXPANSION §A.3），故本枚举不包含管理端审批语义的码位。
 */
public enum CRefundErrorCode implements ErrorCode {

    /** 活动已开始，门票不支持退款（BR-REF-004） */
    EVENT_STARTED(40601, "活动已开始，门票不支持退款"),

    /** 超过退票截止时间，文案：已超过退票截止时间（活动开始前 {0} 小时），无法申请退票（BR-REF-005） */
    DEADLINE_EXCEEDED(40602, "已超过退票截止时间（活动开始前 {0} 小时），无法申请退票"),

    /** 票券 EXPIRED 不可退（BR-REF-006） */
    TICKET_INVALID(40603, "该门票已失效，无法申请退票"),

    /** 已存在非终态退款申请（BR-VAL-030） */
    DUPLICATE_APPLY(40604, "您已提交过退票申请，请勿重复提交"),

    /** 订单非 PAID 状态（BR-REF-002） */
    ORDER_NOT_PAID(40605, "该订单当前状态不支持申请退票"),

    /** 申请含 USED 票券且全部不可退（BR-REF-003） */
    TICKET_USED(40606, "已核销的门票不支持退款"),

    /** 越权访问退款单（BR-VAL-003） */
    REFUND_NOT_FOUND(40607, "退款申请不存在或无权访问"),

    /** 票券 TRANSFERRING 不可退（BR-REF-002） */
    TICKET_TRANSFERRING(40608, "该票券正在转让中，暂不可申请退款");

    private final int code;
    private final String message;

    CRefundErrorCode(int code, String message) {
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
