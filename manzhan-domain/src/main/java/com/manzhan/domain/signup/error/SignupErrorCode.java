package com.manzhan.domain.signup.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 报名错误码（号段 {@code 407xx}，契约 §3）。
 */
public enum SignupErrorCode implements ErrorCode {

    /** 200：当前报名状态不允许该审核操作 */
    STATUS_NOT_ALLOWED(40701, "当前报名状态不允许该审核操作", 200),

    /** 200：报名名额已满（通过数达 quota） */
    QUOTA_FULL(40702, "报名名额已满，请先调整名额", 200),

    /** 400：退回 / 未通过时审核意见必填 */
    OPINION_REQUIRED(40703, "退回或未通过时审核意见必填", 400),

    /** 400：项目已有报名记录，不可删除 */
    ITEM_IN_USE(40704, "项目已有报名记录，不可删除", 400);

    private final int code;
    private final String message;
    private final int httpStatus;

    SignupErrorCode(int code, String message, int httpStatus) {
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
