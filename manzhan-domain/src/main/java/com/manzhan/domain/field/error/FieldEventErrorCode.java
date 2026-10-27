package com.manzhan.domain.field.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 现场事件错误码（号段 {@code 41401~41499}，2026-10-27 新分配）。
 *
 * <p>号段邻近关系：报名 407xx / 转让与通行证 408xx~409xx / 活动 410xx /
 * 志愿者 413xx / **现场事件 414xx**。
 *
 * <p>与既有管理端错误码同口径：HTTP 200 + 业务码，由前端按 code 决定文案。
 */
public enum FieldEventErrorCode implements ErrorCode {

    /** 工单不存在 / 已被删除 */
    EVENT_NOT_FOUND(41401, "现场事件不存在"),

    /** 当前状态不允许该动作（如对已解决的单再认领） */
    STATUS_NOT_ALLOWED(41402, "当前状态不允许该操作"),

    /** 事件类型不在白名单（含刻意未开放的 SAFETY） */
    TYPE_NOT_ALLOWED(41403, "事件类型不支持"),

    /** 严重级别非法 */
    SEVERITY_INVALID(41404, "严重级别不正确"),

    /** 已经是自己的单（重复认领） */
    ALREADY_OWNER(41405, "该事件已由你负责"),

    /** 没有权限看这条单（核销员只能看与自己相关的） */
    NO_ACCESS(41406, "无权查看该事件"),

    /** 关闭必须写原因 */
    CLOSE_REASON_REQUIRED(41407, "请填写关闭原因"),

    /** 解决 / 关闭必须有处理轨迹（防止「点一下就完事」） */
    HANDLE_REQUIRED(41408, "请先填写处理记录再关闭事件"),

    /** 指派目标不能是自己（应走认领） */
    ASSIGN_TO_SELF(41409, "请使用「认领」而不是指派给自己");

    private final int code;
    private final String message;

    FieldEventErrorCode(int code, String message) {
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
