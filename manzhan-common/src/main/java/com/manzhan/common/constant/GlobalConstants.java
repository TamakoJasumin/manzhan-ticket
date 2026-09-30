package com.manzhan.common.constant;

/**
 * 全局常量。
 *
 * <p>本类必须保持零 Web 依赖，可被 manzhan-domain 安全引用。
 */
public final class GlobalConstants {

    /** 链路追踪响应头 / 请求头名称 */
    public static final String TRACE_ID_HEADER = "X-Trace-Id";

    /** MDC 中存放 traceId 的 key，日志 pattern 通过 %X{traceId} 引用 */
    public static final String MDC_TRACE_ID = "traceId";

    /** 统一时区：UTC+8 */
    public static final String ZONE_ASIA_SHANGHAI = "Asia/Shanghai";

    /** 对外时间格式（DATETIME，秒级） */
    public static final String PATTERN_DATETIME = "yyyy-MM-dd HH:mm:ss";

    /** 对外纯日期格式 */
    public static final String PATTERN_DATE = "yyyy-MM-dd";

    /** 令牌请求头 */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    /** 令牌前缀 */
    public static final String TOKEN_PREFIX = "Bearer ";

    private GlobalConstants() {
    }
}
