package com.manzhan.common.core;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.manzhan.common.error.CommonErrorCode;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;

/**
 * 统一响应体。
 *
 * <p>结构与 docs/API-CONTRACTS.md（管理端篇） §2.2 一致：
 * <pre>{@code
 * { "code": 0, "message": "success", "data": {}, "traceId": "2f1a9c4e7b8d4f10" }
 * }</pre>
 *
 * <p>HTTP 语义约定：参数/格式错误 400、未登录 401、越权 403、服务端异常 500，
 * <b>其余业务失败统一 HTTP 200 + 非 0 业务码</b>。
 *
 * @param <T> 业务数据类型
 */
@Getter
@Setter
public class R<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 0 = 成功，非 0 = 业务错误码 */
    private int code;

    /** 面向用户的提示，成功为 success */
    private String message;

    /** 业务数据，无返回体时为 null */
    private T data;

    /** 链路追踪 ID，同时写入响应头 X-Trace-Id，由 TraceIdResponseAdvice 回填 */
    private String traceId;

    public R() {
    }

    public R(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> ok(T data) {
        return new R<>(CommonErrorCode.SUCCESS.code(), CommonErrorCode.SUCCESS.message(), data);
    }

    public static <T> R<T> fail(ErrorCode errorCode) {
        return new R<>(errorCode.code(), errorCode.message(), null);
    }

    public static <T> R<T> fail(ErrorCode errorCode, String message) {
        return new R<>(errorCode.code(), message, null);
    }

    public static <T> R<T> fail(int code, String message) {
        return new R<>(code, message, null);
    }

    /**
     * 便捷判断。加 {@code @JsonIgnore}：否则 Jackson 会把 {@code isSuccess()} 当成
     * 名为 success 的属性输出，导致响应体多出一个契约中不存在的字段。
     */
    @JsonIgnore
    public boolean isSuccess() {
        return this.code == CommonErrorCode.SUCCESS.code();
    }
}
