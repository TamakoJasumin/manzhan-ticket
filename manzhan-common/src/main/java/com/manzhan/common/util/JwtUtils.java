package com.manzhan.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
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
 * <p>密钥长度约束：HS256 要求至少 256 bit，即 <b>32 个字节</b>，
 * 短于该长度时 {@link Keys#hmacShaKeyFor(byte[])} 会抛 {@code WeakKeyException}。
 * 建议配置为 48 位以上随机字符串，并通过环境变量注入，严禁入库。
 */
public final class JwtUtils {

    private JwtUtils() {
    }

    /** 由密钥字符串构造 HMAC-SHA 签名密钥。 */
    public static SecretKey secretKey(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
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
