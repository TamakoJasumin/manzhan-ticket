package com.manzhan.domain.signup.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 报名运营类错误码（批量审核 SIG-10 / 手工补签 SIG-13），号段 {@code 407xx}（契约 §3.6）。
 *
 * <p><b>为什么不直接往 {@link SignupErrorCode} 里加</b>：本批次为多人并行开发，
 * 既有枚举文件由其他同学负责，为避免互相覆盖，这里<b>新增</b>一个枚举承载
 * {@link SignupErrorCode} 尚未覆盖的编码，语义与 {@link SignupErrorCode} 互补。
 *
 * <p><b>关于 {@code 40701}</b>：该码已在 {@link SignupErrorCode#STATUS_NOT_ALLOWED}
 * 中被占用，但文案是「审核」语义（当前报名状态不允许该审核操作）；
 * 而契约 §3.6 中 {@code 40701} 的原文是「您已完成签到，不可重复签到」（重复签到场景）。
 * 故此处按<b>签到语义</b>重新声明同一编码，文案严格取契约原文，
 * 保证前端按码取文案时不出现「审核」字样。
 */
public enum SignupOperationErrorCode implements ErrorCode {

    /** 200：重复签到（契约 §3.6 `40701`，BR-VAL-039、BR-SIG-010） */
    CHECKIN_DUPLICATE(40701, "您已完成签到，不可重复签到", 200),

    /** 400：退回 / 未通过未填意见（契约 §3.6 `40721`，BR-SIG-007） */
    AUDIT_OPINION_REQUIRED(40721, "请填写审核意见", 400),

    /** 200：非 {@code APPROVED} 记录签到（契约 §3.6 `40723`，BR-SIG-010） */
    SIGNUP_NOT_APPROVED(40723, "该报名未通过，无法签到", 200),

    /** 400：手工补签未填原因（契约 §3.6 `40724`，BR-SIG-011） */
    CHECKIN_REMARK_REQUIRED(40724, "请填写补签原因", 400);

    private final int code;
    private final String message;
    private final int httpStatus;

    SignupOperationErrorCode(int code, String message, int httpStatus) {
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
