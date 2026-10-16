package com.manzhan.common.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 通用错误码。取值为 docs/API-CONTRACTS.md（管理端篇） §3.1 中已定义的编码，不自行发明。
 *
 * <p>HTTP 状态严格对齐契约 §3.1 表格的第 2 列；未列出的按契约
 * 「其余业务失败统一 HTTP 200」处理。
 *
 * <p>各业务域的错误码在各自模块内按号段另行定义，不在此处堆砌。
 */
public enum CommonErrorCode implements ErrorCode {

    /** 成功 */
    SUCCESS(0, "success", 200),

    /** 401：JWT 缺失 / 过期 / 签名错误 / 已被强制失效（BR-VAL-001） */
    UNAUTHORIZED(40001, "登录已过期，请重新登录", 401),

    /** 400：请求参数非空 / 类型 / 长度校验失败（BR-VAL-002） */
    PARAM_ERROR(40002, "参数不合法", 400),

    /** 403：资源归属校验失败（BR-VAL-003） */
    ACCESS_DENIED(40003, "无权访问该资源", 403),

    /** 403：@PreAuthorize 权限不足（BR-VAL-053） */
    FORBIDDEN(40021, "无操作权限", 403),

    /** 403：只读观察者调导出接口（BR-VAL-056） */
    READONLY_NO_EXPORT(40022, "只读账号无导出权限", 403),

    /** 404：按 id 查询不到记录（含逻辑删除后） */
    NOT_FOUND(40050, "数据不存在或已被删除", 404),

    /** 500：未捕获异常 */
    SYSTEM_ERROR(50000, "系统繁忙，请稍后重试", 500),

    /** 500：乐观锁冲突（version 不匹配） */
    CONCURRENT_CONFLICT(50001, "数据并发冲突，请刷新后重试", 500);

    private final int code;
    private final String message;
    private final int httpStatus;

    CommonErrorCode(int code, String message, int httpStatus) {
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
