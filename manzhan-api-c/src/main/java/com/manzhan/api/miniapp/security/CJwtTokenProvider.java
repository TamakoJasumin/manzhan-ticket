package com.manzhan.api.miniapp.security;

import com.manzhan.api.miniapp.config.CJwtProperties;
import com.manzhan.common.util.JwtUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * C 端 JWT 签发与解析（access + refresh 双令牌）。
 *
 * <p>Claims 对齐 ARCHITECTURE-C-EXPANSION Part G：{@code sub=openid}、
 * {@code userId} / {@code openid} / {@code typ} / {@code jti} / {@code iat} / {@code exp}，
 * {@code typ ∈ {ACCESS, REFRESH}}：
 * <ul>
 *   <li>{@code typ} 防止 refresh token 被当作 access token 冒用；</li>
 *   <li>{@code jti} 是会话定位钥匙：access 会话（{@code c:session:{userId}}）存的是
 *       当前 access 的 jti，refresh 令牌键（{@code c:refresh:{jti}}）本身以 jti 为键，
 *       支持一次性轮换。</li>
 * </ul>
 *
 * <p>与管理端隔离：复用 common 的 {@link JwtUtils}（纯工具、不感知双体系），
 * 密钥取 {@code jwt.c.secret}，与 {@code jwt.admin.secret} 不同 → 管理端令牌拿来验签必失败。
 */
@Component
public class CJwtTokenProvider {

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_OPENID = "openid";
    private static final String CLAIM_JTI = "jti";
    private static final String CLAIM_TYP = "typ";

    private static final String TYPE_ACCESS = "ACCESS";
    private static final String TYPE_REFRESH = "REFRESH";

    private final CJwtProperties properties;

    public CJwtTokenProvider(CJwtProperties properties) {
        this.properties = properties;
    }

    /** access token 有效期，同时用于 Redis 会话 TTL（滑动过期）。 */
    public Duration accessTtl() {
        return Duration.ofSeconds(properties.getAccessTtlSeconds());
    }

    /** refresh token 有效期（冻结值 30 天）。 */
    public Duration refreshTtl() {
        return Duration.ofSeconds(properties.getRefreshTtlSeconds());
    }

    /** 登录成功后签发 access token（jti 随机生成并回传给会话存储）。 */
    public String createAccess(Long userId, String openid) {
        Map<String, Object> claims = new HashMap<>(8);
        claims.put(CLAIM_USER_ID, userId);
        claims.put(CLAIM_OPENID, openid);
        claims.put(CLAIM_JTI, newJti());
        claims.put(CLAIM_TYP, TYPE_ACCESS);
        return JwtUtils.build(properties.getSecret(), accessTtl(), claims);
    }

    /** 签发 refresh token（有效性由 Redis 键决定，见 {@link CRefreshTokenStore}）。 */
    public String createRefresh(Long userId, String openid) {
        Map<String, Object> claims = new HashMap<>(8);
        claims.put(CLAIM_USER_ID, userId);
        claims.put(CLAIM_OPENID, openid);
        claims.put(CLAIM_JTI, newJti());
        claims.put(CLAIM_TYP, TYPE_REFRESH);
        return JwtUtils.build(properties.getSecret(), refreshTtl(), claims);
    }

    /**
     * 解析 access token。
     *
     * @return 解析失败（签名错误 / 过期 / 格式非法 / typ 不是 ACCESS）返回 {@code null}，
     *         由过滤器决定「不认证」并交由入口点统一返回 401，避免过滤器散布响应逻辑
     */
    public CUserPrincipal parseAccess(String token) {
        Claims claims = parseTyp(token, TYPE_ACCESS);
        if (claims == null) {
            return null;
        }
        Number userId = claims.get(CLAIM_USER_ID, Number.class);
        String openid = claims.get(CLAIM_OPENID, String.class);
        String jti = claims.get(CLAIM_JTI, String.class);
        if (userId == null || jti == null) {
            return null;
        }
        return new CUserPrincipal(userId.longValue(), openid, jti);
    }

    /**
     * 解析 refresh token。
     *
     * @return 非法或不是 REFRESH 类型返回 {@code null}
     */
    public RefreshTicket parseRefresh(String token) {
        Claims claims = parseTyp(token, TYPE_REFRESH);
        if (claims == null) {
            return null;
        }
        Number userId = claims.get(CLAIM_USER_ID, Number.class);
        String openid = claims.get(CLAIM_OPENID, String.class);
        String jti = claims.get(CLAIM_JTI, String.class);
        if (userId == null || jti == null) {
            return null;
        }
        return new RefreshTicket(userId.longValue(), openid, jti);
    }

    /** refresh token 解析结果：一次性轮换时定位旧令牌并删除。 */
    public record RefreshTicket(Long userId, String openid, String jti) {
    }

    // ==================== 内部工具 ====================

    private Claims parseTyp(String token, String expectedTyp) {
        try {
            Claims claims = JwtUtils.parse(properties.getSecret(), token);
            if (!expectedTyp.equals(claims.get(CLAIM_TYP, String.class))) {
                return null;
            }
            return claims;
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    /** 会话标识：UUID 去连字符（32 位，Key 里可读且无特殊字符）。 */
    private String newJti() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
