package com.manzhan.common.util;

import com.manzhan.common.constant.GlobalConstants;
import org.slf4j.MDC;
import org.springframework.util.StringUtils;

import java.util.UUID;

/**
 * traceId 工具：生成 16 位十六进制追踪 ID 并绑定到 MDC。
 *
 * <p>MDC 是 ThreadLocal 语义，<b>必须在请求结束时清理</b>（由 TraceIdFilter 的 finally 保证），
 * 否则线程池复用会串号。
 */
public final class TraceIdUtils {

    private static final int TRACE_ID_LENGTH = 16;

    private TraceIdUtils() {
    }

    /** 生成 16 位十六进制 traceId，例如 {@code 2f1a9c4e7b8d4f10}。 */
    public static String generate() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, TRACE_ID_LENGTH);
    }

    /** 写入 MDC；传入空值时不覆盖已有值。 */
    public static void putToMdc(String traceId) {
        if (StringUtils.hasText(traceId)) {
            MDC.put(GlobalConstants.MDC_TRACE_ID, traceId);
        }
    }

    /** 从 MDC 读取当前 traceId，可能为 null。 */
    public static String getFromMdc() {
        return MDC.get(GlobalConstants.MDC_TRACE_ID);
    }

    /** 清理 MDC，避免线程复用串号。 */
    public static void clearMdc() {
        MDC.remove(GlobalConstants.MDC_TRACE_ID);
    }
}
