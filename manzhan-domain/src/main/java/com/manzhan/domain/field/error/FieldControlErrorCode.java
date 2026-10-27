package com.manzhan.domain.field.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 现场限流错误码（号段 {@code 41501~41599}，2026-10-27 新分配）。
 *
 * <p>承接现场事件 414xx；同一模块族内按「事件 414 / 限流 415」分段，
 * 便于日志里一眼看出是哪条链路。
 */
public enum FieldControlErrorCode implements ErrorCode {

    /** 指令不存在 */
    CONTROL_NOT_FOUND(41501, "限流指令不存在"),

    /** 当前状态不允许该动作（已解除/已到期仍要确认等） */
    STATUS_NOT_ALLOWED(41502, "当前状态不允许该操作"),

    /** scope 取值非法 */
    SCOPE_INVALID(41503, "限流范围不正确"),

    /** level 取值非法 */
    LEVEL_INVALID(41504, "限流级别不正确"),

    /** 指定入口但没给入口列表 */
    AREA_REQUIRED(41505, "请选择要限流的入口"),

    /** 高风险指令尚未完成第二人确认 */
    CONFIRM_REQUIRED(41506, "该指令需要第二名负责人确认后才能执行"),

    /** 发起人不能自己确认（双人确认的意义就在这里） */
    CONFIRM_SELF(41507, "不能由发起人自己确认，请找另一位负责人"),

    /** 已确认过 */
    ALREADY_CONFIRMED(41508, "该指令已确认"),

    /** 无法执行必须写原因 */
    FAIL_REASON_REQUIRED(41509, "请说明无法执行的原因"),

    /** 回执类型非法 */
    ACK_TYPE_INVALID(41510, "回执类型不正确"),

    /** 已解除/已到期仍尝试回报 */
    ALREADY_CLOSED(41511, "该指令已结束，不能再回报");

    private final int code;
    private final String message;

    FieldControlErrorCode(int code, String message) {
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
