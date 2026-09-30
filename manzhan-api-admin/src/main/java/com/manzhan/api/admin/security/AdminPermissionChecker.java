package com.manzhan.api.admin.security;

import org.springframework.stereotype.Component;

/**
 * 权限判断 bean，供 SpEL 调用：{@code @PreAuthorize("@admAuth.has('adm:event:create')")}。
 *
 * <p><b>为什么不用裸的 {@code hasAuthority(...)}</b>：超管的 {@code perms} 是通配符
 * {@code ["*"]}（契约 API-AUTH-04 明示），它**不等于**任何一个具体权限串，
 * 用 {@code hasAuthority('adm:event:create')} 会把超管也挡在门外。
 * 本 bean 把「超管直接放行」这条规则收敛到一处，避免每个接口各自判断 isSuper。
 *
 * <p>bean 名固定为 {@code admAuth}，改名会静默失效（SpEL 解析不到会抛异常，
 * 但若写成 {@code @PreAuthorize("true")} 这类字符串则不会）—— 故此处显式声明名称。
 */
@Component("admAuth")
public class AdminPermissionChecker {

    /** 是否持有某权限点；超管恒为 true。 */
    public boolean has(String permCode) {
        return SecurityUtils.currentPrincipal().hasPerm(permCode);
    }

    /** 持有其中任意一个即可（对应 {@code hasAnyAuthority}）。 */
    public boolean hasAny(String... permCodes) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        if (principal.isSuper()) {
            return true;
        }
        for (String perm : permCodes) {
            if (principal.hasPerm(perm)) {
                return true;
            }
        }
        return false;
    }

    /** 是否超管。 */
    public boolean isSuper() {
        return SecurityUtils.currentPrincipal().isSuper();
    }
}
