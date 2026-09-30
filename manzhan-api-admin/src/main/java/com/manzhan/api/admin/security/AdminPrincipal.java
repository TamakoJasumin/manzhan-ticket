package com.manzhan.api.admin.security;

import java.io.Serializable;
import java.util.List;

/**
 * 当前登录管理员的轻量身份（放在 Spring Security 的 Authentication.principal 里）。
 *
 * <p>只承载**鉴权判断所需**的字段，不含菜单树等重数据 —— profile 接口需要完整视图时
 * 再按 {@code adminId} 现查一次，避免把大对象塞进每个请求的上下文。
 */
public record AdminPrincipal(
        Long adminId,
        String username,
        boolean isSuper,
        List<String> roles,
        List<String> perms) implements Serializable {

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
