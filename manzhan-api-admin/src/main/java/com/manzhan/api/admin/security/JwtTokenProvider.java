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
 * 管理端 JWT 签发与解析。
 *
 * <p>Claims 严格对齐契约 API-AUTH-02：{@code adminId} / {@code roles} / {@code perms} / {@code isSuper} / {@code exp}。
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

    private final AdminJwtProperties properties;

    public JwtTokenProvider(AdminJwtProperties properties) {
        this.properties = properties;
    }

    /** 令牌有效期，同时用于 Redis 会话 TTL。 */
    public Duration ttl() {
        return Duration.ofSeconds(properties.getTtlSeconds());
    }

    /** 按登录人视图签发令牌。 */
    public String create(AdminProfile profile) {
        Map<String, Object> claims = new HashMap<>(6);
        claims.put(CLAIM_ADMIN_ID, profile.getId());
        claims.put(CLAIM_USERNAME, profile.getUsername());
        claims.put(CLAIM_ROLES, profile.getRoles());
        claims.put(CLAIM_PERMS, profile.getPerms());
        claims.put(CLAIM_IS_SUPER, profile.isSuper());
        return JwtUtils.build(properties.getSecret(), ttl(), claims);
    }

    /**
     * 解析令牌。
     *
     * @return 解析失败（签名错误 / 过期 / 格式非法）返回 {@code null}，
     *         由过滤器决定「不认证」并交由入口点统一返回 401，避免在过滤器里散布响应逻辑
     */
    public AdminPrincipal parse(String token) {
        try {
            Claims claims = JwtUtils.parse(properties.getSecret(), token);
            Number adminId = claims.get(CLAIM_ADMIN_ID, Number.class);
            if (adminId == null) {
                return null;
            }
            return new AdminPrincipal(
                    adminId.longValue(),
                    claims.get(CLAIM_USERNAME, String.class),
                    Boolean.TRUE.equals(claims.get(CLAIM_IS_SUPER, Boolean.class)),
                    readStringList(claims.get(CLAIM_ROLES)),
                    readStringList(claims.get(CLAIM_PERMS)));
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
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
