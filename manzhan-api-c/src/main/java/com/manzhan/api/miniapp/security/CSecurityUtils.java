package com.manzhan.api.miniapp.security;

import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 取当前登录 C 端用户的工具。
 *
 * <p>领域层（manzhan-domain）<b>不允许</b>读 {@code SecurityContextHolder}
 * （会让业务内核耦合安全框架，ARCHITECTURE.md §4 实现约定）。
 * 因此身份的解析只发生在 Web 层，解析后以 {@code userId} 普通参数传给领域服务。
 */
public final class CSecurityUtils {

    private CSecurityUtils() {
    }

    /** 当前登录用户；未登录抛 {@code 40001}（HTTP 401）。 */
    public static CUserPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof CUserPrincipal principal)) {
            throw new BizException(CommonErrorCode.UNAUTHORIZED);
        }
        return principal;
    }

    /** 当前用户 ID，Controller 解析后作为参数传入 domain（领域层不读安全上下文）。 */
    public static Long currentUserId() {
        return currentPrincipal().userId();
    }

    /**
     * 当前用户 ID；<b>未登录返回 {@code null} 而不抛异常</b>。
     *
     * <p>用于「免登录但仍想区分游客与登录用户」的读接口（目前唯一消费点：
     * API-C-031 留言列表的 {@code canPublish}）。免登录白名单路径上
     * {@code CJwtAuthFilter} 依然会解析合法令牌并写入上下文，
     * 所以带 token 的游客请求这里拿得到 userId，不带 token 的就是 null。
     *
     * <p>⚠️ 令牌过期/非法时是 {@code null}（退化游客），不是 401 ——
     * 白名单路径不校验认证失败，这是预期行为。
     */
    public static Long currentUserIdOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CUserPrincipal principal) {
            return principal.userId();
        }
        return null;
    }

    /** 当前用户 openid（微信侧调用时使用）。 */
    public static String currentOpenid() {
        return currentPrincipal().openid();
    }
}
