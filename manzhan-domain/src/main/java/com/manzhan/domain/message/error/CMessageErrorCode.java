package com.manzhan.domain.message.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端留言板错误码（号段 {@code 40801~40805}）。
 *
 * <p>与 docs/API-CONTRACT-MINIAPP.md §3.8 的留言部分逐条对齐。
 * {@code 40802} 承载两种触发条件（频控 / 内容重复），对应两个枚举项。
 */
public enum CMessageErrorCode implements ErrorCode {

    /** 命中敏感词且策略为 REJECT（BR-MSG-001~003） */
    SENSITIVE_REJECTED(40801, "留言包含违规内容（涉及票务交易），请修改后再发布"),

    /** 同一用户同一活动触发频率限制（BR-MSG-004） */
    RATE_LIMITED(40802, "留言过于频繁，请稍后再试"),

    /** 1 小时内重复发布相同内容（BR-MSG-004） */
    DUPLICATE_CONTENT(40802, "请勿重复发布相同内容"),

    /** 封禁用户发布（BR-MSG-008） */
    USER_BANNED(40803, "账号已被限制，暂无法发布留言"),

    /** 内容长度越界（1-1000 字） */
    CONTENT_LENGTH_INVALID(40804, "留言内容长度需在 1-1000 字之间"),

    /** 活动 FINISHED 后留言板关闭（BR-MSG-009） */
    BOARD_CLOSED(40805, "该活动已结束，留言板已关闭");

    private final int code;
    private final String message;

    CMessageErrorCode(int code, String message) {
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
