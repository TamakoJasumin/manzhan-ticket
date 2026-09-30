package com.manzhan.api.admin.security;

import com.manzhan.api.admin.config.AdminJwtProperties;
import com.manzhan.common.util.JwtUtils;
import com.manzhan.domain.admin.model.AdminProfile;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端 JWT 签发与解析（access + refresh 双令牌）。
 *
 * <p>access token 的 Claims 对齐契约 API-AUTH-02：{@code adminId} / {@code username} /
 * {@code roles} / {@code perms} / {@code isSuper} / {@code exp}，并额外携带：
 * <ul>
 *   <li>{@code typ} —— 令牌类型（{@code ACCESS} / {@code REFRESH}），
 *       防止 refresh token 被当作 access token 冒用；</li>
 *   <li>{@code sid} —— 会话标识，与 Redis 会话键、刷新令牌键一一对应，
 *       是「同一账号多会话并存」下定位单个会话的钥匙。</li>
 * </ul>
 *
 * <p>refresh token 同样是 JWT（同一密钥、{@code typ=REFRESH}），但真正决定其有效性的是
 * Redis 中的刷新令牌键（{@link AdminTokenStore#hasRefresh}）—— 这样才能支持
 * 「轮换 + 吊销列表」，纯 JWT 做不到撤销。
 *
 * <p>复用 common 的 {@link JwtUtils}（纯工具、不感知双体系），密钥由本模块的
 * {@link AdminJwtProperties} 注入 —— C 端用另一把密钥，因此两端令牌**互不通用**。
 */
@Component
public class JwtTokenProvider {

    private static final String CLAIM_ADMIN_ID = "adminId";
    private static final String CLAIM_USERNAME = "username";
    private static final String CLAIM_ROLES = "roles";
    private static final String CLAIM_PERMS = "perms";
    private static final String CLAIM_IS_SUPER = "isSuper";
    private static final String CLAIM_SID = "sid";
    private static final String CLAIM_TYP = "typ";

    private static final String TYPE_ACCESS = "ACCESS";
    private static final String TYPE_REFRESH = "REFRESH";

    private final AdminJwtProperties properties;

    public JwtTokenProvider(AdminJwtProperties properties) {
        this.properties = properties;
    }

    /** access token 有效期，同时用于 Redis 会话 TTL。 */
    public Duration ttl() {
        return Duration.ofSeconds(properties.getTtlSeconds());
    }

    /** refresh token 有效期（默认 7 天）。 */
    public Duration refreshTtl() {
        return Duration.ofSeconds(properties.getRefreshTtlSeconds());
    }

    /** 按登录人视图签发 access token。 */
    public String create(AdminProfile profile, String sessionId) {
        Map<String, Object> claims = new HashMap<>(8);
        claims.put(CLAIM_ADMIN_ID, profile.getId());
        claims.put(CLAIM_USERNAME, profile.getUsername());
        claims.put(CLAIM_ROLES, profile.getRoles());
        claims.put(CLAIM_PERMS, profile.getPerms());
        claims.put(CLAIM_IS_SUPER, profile.isSuper());
        claims.put(CLAIM_SID, sessionId);
        claims.put(CLAIM_TYP, TYPE_ACCESS);
        return JwtUtils.build(properties.getSecret(), ttl(), claims);
    }

    /** 按会话签发 refresh token（有效性由 Redis 吊销列表决定，见 {@link AdminTokenStore}）。 */
    public String createRefresh(Long adminId, String sessionId) {
        Map<String, Object> claims = new HashMap<>(4);
        claims.put(CLAIM_ADMIN_ID, adminId);
        claims.put(CLAIM_SID, sessionId);
        claims.put(CLAIM_TYP, TYPE_REFRESH);
        return JwtUtils.build(properties.getSecret(), refreshTtl(), claims);
    }

    /**
     * 解析 access token。
     *
     * @return 解析失败（签名错误 / 过期 / 格式非法 / 缺 sid / typ 不是 ACCESS）返回
     *         {@code null}，由过滤器决定「不认证」并交由入口点统一返回 401，
     *         避免在过滤器里散布响应逻辑
     */
    public AdminPrincipal parse(String token) {
        try {
            Claims claims = JwtUtils.parse(properties.getSecret(), token);
            Number adminId = claims.get(CLAIM_ADMIN_ID, Number.class);
            String sessionId = claims.get(CLAIM_SID, String.class);
            if (adminId == null || sessionId == null || !TYPE_ACCESS.equals(claims.get(CLAIM_TYP))) {
                return null;
            }
            return new AdminPrincipal(
                    adminId.longValue(),
                    claims.get(CLAIM_USERNAME, String.class),
                    Boolean.TRUE.equals(claims.get(CLAIM_IS_SUPER, Boolean.class)),
                    readStringList(claims.get(CLAIM_ROLES)),
                    readStringList(claims.get(CLAIM_PERMS)),
                    sessionId);
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * 解析 refresh token。
     *
     * @return 非法或不是 REFRESH 类型返回 {@code null}；合法返回会话票据
     */
    public RefreshTicket parseRefresh(String token) {
        try {
            Claims claims = JwtUtils.parse(properties.getSecret(), token);
            if (!TYPE_REFRESH.equals(claims.get(CLAIM_TYP))) {
                return null;
            }
            Number adminId = claims.get(CLAIM_ADMIN_ID, Number.class);
            String sessionId = claims.get(CLAIM_SID, String.class);
            if (adminId == null || sessionId == null) {
                return null;
            }
            return new RefreshTicket(adminId.longValue(), sessionId);
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }

    /** refresh token 解析结果：定位到某账号的某个会话。 */
    public record RefreshTicket(Long adminId, String sessionId) {
    }

    /** JWT 里的数组反序列化后是 List<?>，逐项转 String，避免 ClassCastException。 */
    private List<String> readStringList(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }
}
