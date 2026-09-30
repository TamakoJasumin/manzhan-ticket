package com.manzhan.common.error;

import com.manzhan.common.core.ErrorCode;

/**
 * 业务异常。
 *
 * <p>设计要点：
 * <ul>
 *   <li>只携带错误码与占位符参数，<b>不采集堆栈</b>（{@code writableStackTrace = false}）。
 *       业务异常是预期分支，采集堆栈纯属浪费；只有系统级异常才需要堆栈。</li>
 *   <li>因此全局异常处理器对业务异常只记 warn 且不打堆栈，对未知异常才记 error + 堆栈。</li>
 * </ul>
 *
 * <p>用法：
 * <pre>{@code
 * throw new BizException(CommonErrorCode.NOT_FOUND);
 * throw new BizException(AdminErrorCode.ACCOUNT_LOCKED, 15);      // 文案：账号已锁定，请 {0} 分钟后重试
 * throw new BizException(40002, "每单最多购买 6 张");
 * }</pre>
 */
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 业务错误码 */
    private final int code;

    /** 该错误码对应的 HTTP 状态码（契约要求，见 {@link com.manzhan.common.core.ErrorCode#httpStatus()}） */
    private final int httpStatus;

    /** 消息占位符参数，按 {0}、{1} 顺序替换 */
    private final transient Object[] args;

    public BizException(ErrorCode errorCode, Object... args) {
        super(errorCode.message(), null, false, false);
        this.code = errorCode.code();
        this.httpStatus = errorCode.httpStatus();
        this.args = args;
    }

    /** 需要覆盖提示文案时使用，HTTP 状态取默认 200（契约「其余业务失败统一 200」）。 */
    public BizException(int code, String message, Object... args) {
        this(code, 200, message, args);
    }

    /** 需要同时覆盖文案与 HTTP 状态时使用。 */
    public BizException(int code, int httpStatus, String message, Object... args) {
        super(message, null, false, false);
        this.code = code;
        this.httpStatus = httpStatus;
        this.args = args;
    }

    public int getCode() {
        return code;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public Object[] getArgs() {
        return args;
    }
}
