package com.manzhan.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

/**
 * JWT 工具。
 *
 * <p><b>本类是纯工具，不感知「双体系」。</b>密钥由调用方从各自的配置注入：
 * C 端用 {@code jwt.c.secret}，管理端用 {@code jwt.admin.secret}，两者必须不同，
 * 以此保证两套令牌互不通用（见 docs/ARCHITECTURE.md §4）。
 *
 * <p><b>密钥派生：</b>为免去「原始密钥必须 ≥32 字节」的约束（jjwt 的
 * {@code Keys.hmacShaKeyFor} 在密钥不足 256 bit 时会抛 {@code WeakKeyException}），
 * 这里把任意非空密钥字符串经 <b>SHA-256 派生为固定的 256-bit HMAC-SHA256 密钥</b>。
 * 这既兼容任意长度的配置值（含短密钥），又保证满足 HS256 的密钥长度要求，且不同字符串
 * 派生出不同密钥，C / 管理端隔离性不受影响。
 * 密钥仍应通过环境变量注入、严禁入库、且两端必须不同。
 */
public final class JwtUtils {

    private JwtUtils() {
    }

    /** 由密钥字符串派生出 256-bit 的 HMAC-SHA256 签名密钥。 */
    public static SecretKey secretKey(String secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(secret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(digest, "HmacSHA256");
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JLS 强制要求的算法，正常环境不可能缺失；转为非受检异常透出。
            throw new IllegalStateException("SHA-256 算法不可用，无法派生 JWT 密钥", e);
        }
    }

    /**
     * 签发令牌。
     *
     * @param secret 签名密钥，两个体系各自不同
     * @param ttl    有效期
     * @param claims 自定义声明（如 C 端的 userId/openid，管理端的 adminId/roles/perms）
     */
    public static String build(String secret, Duration ttl, Map<String, Object> claims) {
        Instant now = Instant.now();
        return Jwts.builder()
                .claims(claims)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(secretKey(secret))
                .compact();
    }

    /**
     * 校验并解析令牌。
     *
     * @throws io.jsonwebtoken.JwtException 签名不合法、已过期或格式错误
     */
    public static Claims parse(String secret, String token) {
        return Jwts.parser()
                .verifyWith(secretKey(secret))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
