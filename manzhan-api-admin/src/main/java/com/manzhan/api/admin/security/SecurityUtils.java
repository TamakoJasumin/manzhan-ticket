package com.manzhan.api.admin.security;

import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.error.BizException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 取当前登录人的工具。
 *
 * <p>领域层（manzhan-domain）**不允许**读 {@code SecurityContextHolder}
 * （会让业务内核耦合安全框架，见 ARCHITECTURE.md §4 的实现约定）。
 * 因此身份的解析只发生在 Web 层，解析后以普通参数传给领域服务。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    /** 当前登录人；未登录抛 {@code 40001}（HTTP 401）。 */
    public static AdminPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AdminPrincipal principal)) {
            throw new BizException(CommonErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    /** 当前登录人 ID，常用于写操作日志与数据归属校验。 */
    public static Long currentAdminId() {
        return currentPrincipal().adminId();
    }

    /** 当前登录人是否超管。 */
    public static boolean isSuper() {
        return currentPrincipal().isSuper();
    }
}
