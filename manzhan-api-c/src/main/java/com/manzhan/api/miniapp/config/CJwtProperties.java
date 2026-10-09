package com.manzhan.api.miniapp.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * C 端 JWT 配置（{@code jwt.c.*}）。
 *
 * <p><b>密钥必须与管理端不同</b>：{@code jwt.c.secret} ≠ {@code jwt.admin.secret}，
 * 这是「双体系令牌互不通用」的核心保障之一（ARCHITECTURE.md §4）。
 * 密钥通过环境变量 {@code JWT_C_SECRET} 注入，严禁入库、严禁两把密钥相同。
 *
 * <p>有效期冻结值（BUSINESS-RULES.md §10.1 第 40/41 项，2026-10-01 拍板）：
 * access 7200 秒（2 小时，与管理端会话语义对齐）、refresh 2592000 秒（30 天，移动端常驻）。
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "jwt.c")
public class CJwtProperties {

    /**
     * 签名密钥。生产环境用环境变量 {@code JWT_C_SECRET} 注入。
     *
     * <p>{@code @NotBlank} 让「忘了配密钥」在**启动期就失败**。
     * 密钥字符串由 {@link com.manzhan.common.util.JwtUtils#secretKey(String)} 经 SHA-256
     * 派生为 256-bit HMAC 密钥，因此对长度无硬性约束（任意非空字符串均可），
     * 但仍应保持足够随机性、且与管理端 {@code jwt.admin.secret} 不同。
     */
    @NotBlank(message = "必须配置 jwt.c.secret（生产环境用环境变量 JWT_C_SECRET 注入）")
    private String secret;

    /** access token 有效期（秒），冻结值 7200（2 小时）。 */
    @Positive(message = "jwt.c.access-ttl-seconds 必须为正数")
    private long accessTtlSeconds = 7200L;

    /** refresh token 有效期（秒），冻结值 2592000（30 天）。 */
    @Positive(message = "jwt.c.refresh-ttl-seconds 必须为正数")
    private long refreshTtlSeconds = 2592000L;
}
