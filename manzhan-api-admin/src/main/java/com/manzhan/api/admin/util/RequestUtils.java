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

    // ==================== 终端信息（安卓值班台 P0） ====================

    /** 客户端持久化的设备标识：{@code X-Device-Id}（服务端不生成、不从 UA 猜）。 */
    public static String deviceId(HttpServletRequest request) {
        return truncate(request.getHeader("X-Device-Id"), 64);
    }

    /**
     * 设备展示名：{@code X-Device-Name}（如 {@code Xiaomi 14 · Android 15}）。
     *
     * <p>缺失时才退回 UA —— UA 只用于「显示得像个人话」，<b>绝不</b>作为身份或去重依据。
     */
    public static String deviceName(HttpServletRequest request) {
        String name = truncate(request.getHeader("X-Device-Name"), 64);
        if (StringUtils.hasText(name)) {
            return name;
        }
        String ua = userAgent(request);
        if (!StringUtils.hasText(ua)) {
            return null;
        }
        // 只取第一个括号前的产品段，UA 原串太长且几乎全是版本号，展示价值为零
        int cut = ua.indexOf(' ');
        String head = cut > 0 ? ua.substring(0, cut) : ua;
        return truncate(head, 64);
    }

    /**
     * 客户端版本号：{@code X-App-Version-Code}。
     *
     * <p>解析失败返回 {@code null}（当作「未上报」，不拦登录）——
     * 一个填错的头不该把用户挡在门外，真正的强制升级由 {@code GET /app/version} 负责。
     */
    public static Integer appVersionCode(HttpServletRequest request) {
        String raw = request.getHeader("X-App-Version-Code");
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            int code = Integer.parseInt(raw.trim());
            return code > 0 ? code : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String truncate(String value, int max) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }
}
