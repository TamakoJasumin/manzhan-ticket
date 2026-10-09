package com.manzhan.api.admin.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 管理端 JWT 配置（{@code jwt.admin.*}）。
 *
 * <p><b>密钥必须与 C 端不同</b>：{@code jwt.admin.secret} ≠ {@code jwt.c.secret}，
 * 这是「双体系令牌互不通用」的唯一保障（ARCHITECTURE.md §4）。
 * 密钥通过环境变量注入，严禁入库。
 *
 * <p>HS256 要求密钥至少 256 bit（32 字节），短于该长度 jjwt 会抛 {@code WeakKeyException}。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "jwt.admin")
public class AdminJwtProperties {

    /**
     * 签名密钥。生产环境用环境变量 {@code JWT_ADMIN_SECRET} 注入。
     *
     * <p>{@code @NotBlank} 让「忘了配密钥」在**启动期就失败**。
     * 密钥字符串由 {@link com.manzhan.common.util.JwtUtils#secretKey(String)} 经 SHA-256
     * 派生为 256-bit HMAC 密钥，因此对长度无硬性约束（任意非空字符串均可），
     * 但仍应保持足够随机性、且与 C 端 {@code jwt.c.secret} 不同。
     */
    @NotBlank(message = "必须配置 jwt.admin.secret（生产环境用环境变量 JWT_ADMIN_SECRET 注入）")
    private String secret;

    /** 令牌有效期（秒），契约默认 7200（2 小时，对应 admin.session_timeout_hours）。 */
    @Positive(message = "jwt.admin.ttl-seconds 必须为正数")
    private long ttlSeconds = 7200L;

    /**
     * 刷新令牌有效期（秒），默认 604800（7 天）。
     *
     * <p>access token 过期后前端凭 refreshToken 静默换新（{@code POST /auth/refresh}），
     * 不再强制重新登录。刷新令牌在 Redis 落库可吊销，登出 / 改密即失效。
     */
    @Positive(message = "jwt.admin.refresh-ttl-seconds 必须为正数")
    private long refreshTtlSeconds = 604800L;
}
