package com.manzhan.common.web;

import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.util.TraceIdUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 链路追踪过滤器：为每个请求生成 / 透传 traceId。
 *
 * <p>行为：
 * <ol>
 *   <li>优先读取请求头 {@code X-Trace-Id}（便于网关或上游透传），缺失则生成 16 位十六进制 ID；</li>
 *   <li>写入 MDC，供日志 pattern 的 {@code %X{traceId}} 引用；</li>
 *   <li>写入响应头 {@code X-Trace-Id}；</li>
 *   <li><b>finally 中清理 MDC</b> —— 线程池复用场景必须清理，否则会串号。</li>
 * </ol>
 */
public class TraceIdFilter extends OncePerRequestFilter implements Ordered {

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = request.getHeader(GlobalConstants.TRACE_ID_HEADER);
        if (!StringUtils.hasText(traceId)) {
            traceId = TraceIdUtils.generate();
        }

        TraceIdUtils.putToMdc(traceId);
        response.setHeader(GlobalConstants.TRACE_ID_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            TraceIdUtils.clearMdc();
        }
    }
}
