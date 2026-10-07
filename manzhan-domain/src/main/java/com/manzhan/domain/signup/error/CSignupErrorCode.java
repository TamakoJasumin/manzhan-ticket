package com.manzhan.domain.signup.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端报名错误码（号段 {@code 40701~40714}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.6 逐条对齐。
 * {@code 40704}（未开始 / 已结束）与 {@code 40712}（超限 / 格式）在契约中各承载两种触发条件，
 * 分别对应两个枚举项。
 */
public enum CSignupErrorCode implements ErrorCode {

    /** 重复签到（BR-SIG-010） */
    CHECKIN_DUPLICATED(40701, "您已完成签到，不可重复签到"),

    /** REJECTED 记录不允许重新提交（只能退回 RETURNED 才可重提） */
    RESUBMIT_AFTER_REJECTED(40702, "该报名未通过，无法重新提交"),

    /** 超过重新提交次数上限，文案：已超过重新提交次数上限（{0} 次），请联系主办方（BR-SIG-008） */
    RESUBMIT_LIMIT_EXCEEDED(40703, "已超过重新提交次数上限（{0} 次），请联系主办方"),

    /** 早于 signup_start_time（BR-SIG-001） */
    SIGNUP_NOT_STARTED(40704, "报名尚未开始"),

    /** 超出报名窗口（BR-SIG-001） */
    SIGNUP_WINDOW_CLOSED(40704, "报名已结束，无法提交"),

    /** 管理端对已退回记录重复审核 */
    STATUS_RETURNED(40705, "该报名已退回，等待用户重新提交"),

    /** signup_item.status = CLOSED / FINISHED（BR-SIG-002） */
    SIGNUP_ITEM_ENDED(40706, "该报名项目已结束"),

    /** 名额已满（BR-SIG-003） */
    QUOTA_FULL(40707, "该报名名额已满"),

    /** 必填字段缺失（BR-SIG-004） */
    FORM_INCOMPLETE(40711, "请完整填写报名信息"),

    /** 附件超限，文案：文件大小不得超过 {0}MB（BR-SIG-005） */
    FILE_TOO_LARGE(40712, "文件大小不得超过 {0}MB"),

    /** 附件格式非法（BR-SIG-005） */
    FILE_FORMAT_INVALID(40712, "仅支持 jpg/png/pdf 格式"),

    /** 已存在非终态报名记录（BR-SIG-006） */
    ALREADY_APPLIED(40713, "您已报名该项目，请勿重复提交"),

    /** 越权访问报名记录（BR-VAL-003） */
    RECORD_NOT_FOUND(40714, "报名记录不存在或无权访问");

    private final int code;
    private final String message;

    CSignupErrorCode(int code, String message) {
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
