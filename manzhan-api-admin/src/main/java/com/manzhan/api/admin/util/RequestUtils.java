package com.manzhan.api.admin.util;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * 请求相关的小工具。
 */
public final class RequestUtils {

    private RequestUtils() {
    }

    /**
     * 取客户端真实 IP。
     *
     * <p>优先级：{@code X-Real-IP} → {@code X-Forwarded-For} 首个地址 → {@code remoteAddr}。
     * 生产环境由 Nginx 注入前两个头（见 ARCHITECTURE.md §3.1），
     * 因此这里取到的是客户端真实 IP 而不是 Nginx 的地址。
     */
    public static String clientIp(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return truncate(realIp);
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            int comma = forwarded.indexOf(',');
            String first = comma > 0 ? forwarded.substring(0, comma) : forwarded;
            return truncate(first.trim());
        }
        return truncate(request.getRemoteAddr());
    }

    /** 库中 ip 列为 VARCHAR(64)，超长会插入失败，故先截断。 */
    private static String truncate(String ip) {
        if (ip == null) {
            return null;
        }
        return ip.length() > 64 ? ip.substring(0, 64) : ip;
    }

    /** User-Agent（库中为 VARCHAR(512)）。 */
    public static String userAgent(HttpServletRequest request) {
        String ua = request.getHeader("User-Agent");
        if (ua == null) {
            return null;
        }
        return ua.length() > 512 ? ua.substring(0, 512) : ua;
    }
}
