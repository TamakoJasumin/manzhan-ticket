package com.manzhan.api.admin.security;

import java.io.Serializable;
import java.util.List;

/**
 * 当前登录管理员的轻量身份（放在 Spring Security 的 Authentication.principal 里）。
 *
 * <p>只承载**鉴权判断所需**的字段，不含菜单树等重数据 —— profile 接口需要完整视图时
 * 再按 {@code adminId} 现查一次，避免把大对象塞进每个请求的上下文。
 *
 * <p>{@code sessionId} 是会话标识（登录时生成、同时写入 Redis 会话键与刷新令牌），
 * 用于多会话并存下的定位：登出只吊销当前会话，改密才吊销该账号全部会话。
 */
public record AdminPrincipal(
        Long adminId,
        String username,
        boolean isSuper,
        List<String> roles,
        List<String> perms,
        String sessionId) implements Serializable {

    /** 超管权限通配符（与 AdminRbacService.PERM_WILDCARD 一致） */
    public static final String WILDCARD = "*";

    /** 是否持有某权限点；超管恒为 true。 */
    public boolean hasPerm(String permCode) {
        if (isSuper) {
            return true;
        }
        return perms != null && perms.contains(permCode);
    }
}
