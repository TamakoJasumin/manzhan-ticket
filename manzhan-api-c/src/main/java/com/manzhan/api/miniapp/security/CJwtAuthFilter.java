package com.manzhan.api.miniapp.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.R;
import com.manzhan.common.error.CommonErrorCode;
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
 * C 端 JWT 认证过滤器（照搬 admin 模式，换主体与密钥）。
 *
 * <p>职责边界（刻意保持简单）：
 * <ol>
 *   <li>解析 Authorization 头拿到令牌；缺失或解析失败 → <b>不设置认证</b>，
 *       直接放行给过滤链后续（由入口点统一返回 401 + {@code 40001}）。</li>
 *   <li>令牌合法 → 校验 Redis 会话（{@link CSessionStore#isValid}）：
 *       已被新登录顶掉 / 已登出 → 写出 {@code 40001} 并中止。</li>
 *   <li>认证通过后刷新会话 TTL（access 有效期按滑动过期计）。</li>
 * </ol>
 */
public class CJwtAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final CJwtTokenProvider tokenProvider;
    private final CSessionStore sessionStore;
    private final ObjectMapper objectMapper;

    public CJwtAuthFilter(CJwtTokenProvider tokenProvider,
                          CSessionStore sessionStore,
                          ObjectMapper objectMapper) {
        this.tokenProvider = tokenProvider;
        this.sessionStore = sessionStore;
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

        CUserPrincipal principal = tokenProvider.parseAccess(token);
        if (principal == null) {
            // 令牌非法/过期：交给入口点返回统一的 401 + 40001
            filterChain.doFilter(request, response);
            return;
        }

        if (!sessionStore.isValid(principal.userId(), principal.jti())) {
            // 会话已被新登录顶掉 / 显式登出 / 封禁吊销
            writeError(response, CommonErrorCode.UNAUTHORIZED.code(),
                    CommonErrorCode.UNAUTHORIZED.message(),
                    HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        sessionStore.touch(principal.userId(), tokenProvider.accessTtl());

        // C 端无权限点体系，authority 仅占位（保证 Authentication 非匿名）
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null,
                        List.of(new SimpleGrantedAuthority("ROLE_C_USER")));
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

    /** 写出统一响应体（含 traceId 与响应头），保证 401/403 与业务响应的结构一致。 */
    private void writeError(HttpServletResponse response, int code, String message, int httpStatus)
            throws IOException {
        String traceId = TraceIdUtils.getFromMdc();
        R<Void> body = R.fail(code, message);
        body.setTraceId(traceId);

        response.setStatus(httpStatus);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(GlobalConstants.TRACE_ID_HEADER, traceId);
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
