package com.manzhan.domain.order.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 订单 / 退款错误码（号段 {@code 402xx}，见 docs/API-CONTRACTS.md（管理端篇） §3）。
 */
public enum OrderErrorCode implements ErrorCode {

    /** 400：已支付订单不可直接关闭（须走退款流程，ORD-03） */
    PAID_CANNOT_CLOSE(40203, "已支付订单不可直接关闭，请走退款流程", 400),

    /** 400：关单原因必填（ORD-03，留痕） */
    CLOSE_REASON_REQUIRED(40221, "关单原因必填", 400),

    /** 400：当前退款状态不允许该操作（REF-03~06 状态机） */
    REFUND_STATUS_NOT_ALLOWED(40220, "当前退款状态不允许该操作", 400),

    /** 403：初审人与复核人不得为同一账号（BR-REF-007b / BR-VAL-032） */
    REFUND_SAME_APPROVER(40222, "初审与复核不可为同一人", 403);

    private final int code;
    private final String message;
    private final int httpStatus;

    OrderErrorCode(int code, String message, int httpStatus) {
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
