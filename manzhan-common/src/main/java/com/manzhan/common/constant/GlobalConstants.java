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

    // ==================== C 端请求头（契约 API-CONTRACTS.md（C 端篇）§2） ====================

    /** 请求链路 ID（客户端生成、服务端透传回响应头，便于两端对账同一请求） */
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    /** 幂等键请求头（下单 24h / 留言 1h / 报名 10min，见 ARCHITECTURE-C-EXPANSION Part G） */
    public static final String IDEMPOTENCY_KEY_HEADER = "X-Idempotency-Key";

    /** 客户端版本号（灰度与问题定位用） */
    public static final String CLIENT_VERSION_HEADER = "X-Client-Version";

    /** 渠道号（运营统计用） */
    public static final String CHANNEL_HEADER = "X-Channel";

    private GlobalConstants() {
    }
}
