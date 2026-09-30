package com.manzhan.api.admin.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.util.TraceIdUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * JWT 认证过滤器。
 *
 * <p>职责边界（刻意保持简单）：
 * <ol>
 *   <li>解析 Authorization 头拿到令牌；缺失或解析失败 → <b>不设置认证</b>，
 *       直接放行给过滤链后续（由入口点统一返回 401 + {@code 40001}）。</li>
 *   <li>令牌合法 → 再校验 Redis 中的会话仍有效（{@link AdminTokenStore#assertAccess}）。
 *       <b>会话已被吊销时直接写出 {@code 40015}</b> 并中止 —— 多会话改造后该错误码
 *       仅表示「显式登出 / 改密后旧令牌仍在使用」，区别于普通的「未登录」。</li>
 *   <li>认证通过后刷新会话 TTL（契约的会话超时是<b>无操作</b> 2 小时，不是固定 2 小时）。</li>
 * </ol>
 */
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenProvider tokenProvider;
    private final AdminTokenStore tokenStore;
    private final ObjectMapper objectMapper;

    public JwtAuthFilter(JwtTokenProvider tokenProvider,
                         AdminTokenStore tokenStore,
                         ObjectMapper objectMapper) {
        this.tokenProvider = tokenProvider;
        this.tokenStore = tokenStore;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String token = resolveToken(request);
        if (token == null) {
            filterChain.doFilter(request, response);
            return;
        }

        AdminPrincipal principal = tokenProvider.parse(token);
        if (principal == null) {
            // 令牌非法/过期：交给入口点返回统一的 401 + 40001
            filterChain.doFilter(request, response);
            return;
        }

        try {
            tokenStore.assertAccess(principal.adminId(), principal.sessionId());
        } catch (BizException ex) {
            writeSessionInvalid(response, ex);
            return;
        }
        tokenStore.touchAccess(principal.adminId(), principal.sessionId(), tokenProvider.ttl());

        List<SimpleGrantedAuthority> authorities = principal.perms().stream()
                .map(SimpleGrantedAuthority::new)
                .toList();
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        filterChain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (!StringUtils.hasText(header) || !header.startsWith(BEARER_PREFIX)) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return StringUtils.hasText(token) ? token : null;
    }

    /** 写出 {@code 40015} 的统一响应体（HTTP 状态取自错误码本身）。 */
    private void writeSessionInvalid(HttpServletResponse response, BizException ex) throws IOException {
        String traceId = TraceIdUtils.getFromMdc();
        R<Void> body = R.fail(ex.getCode(), ex.getMessage());
        body.setTraceId(traceId);

        response.setStatus(ex.getHttpStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(GlobalConstants.TRACE_ID_HEADER, traceId);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
