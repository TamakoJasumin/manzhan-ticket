package com.manzhan.api.admin.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.api.admin.security.AdminTokenStore;
import com.manzhan.api.admin.security.JwtAuthFilter;
import com.manzhan.api.admin.security.JwtTokenProvider;
import com.manzhan.common.constant.GlobalConstants;
import com.manzhan.common.core.R;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.common.util.TraceIdUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 管理端 Spring Security 配置（双体系中的「管理端那一套」）。
 *
 * <p>与 C 端的隔离方式：本配置只存在于 {@code manzhan-api-admin} 模块，
 * C 端 pom 不引入 {@code spring-boot-starter-security}，因此 C 端**在类路径上就没有**
 * 这套过滤链；两端的 JWT 密钥也不同（{@code jwt.admin.secret} ≠ {@code jwt.c.secret}），
 * 令牌互不通用（ARCHITECTURE.md §4）。
 *
 * <p>放行清单刻意保持最小：只有「获取验证码」与「登录」两个接口 + 探活 + 接口文档。
 * 其余一律要求认证 —— 管理端接口含订单、实名、退款审批等敏感能力。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(AdminJwtProperties.class)
public class SecurityConfig {

    /** 无需认证的接口（契约 §4：仅 /auth/login 与 /auth/captcha 放行） */
    private static final String[] WHITELIST = {
            "/api/admin/auth/captcha",
            "/api/admin/auth/login"
    };

    /** 探活与接口文档（文档路径在 prod profile 下由配置关闭，此处放行不影响安全性） */
    private static final String[] INFRA_WHITELIST = {
            "/actuator/health",
            "/actuator/health/**",
            "/actuator/info",
            "/doc.html",
            "/webjars/**",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/swagger-resources/**",
            "/favicon.ico",
            "/error"
    };

    @Bean
    public SecurityFilterChain adminSecurityFilterChain(HttpSecurity http,
                                                        JwtTokenProvider tokenProvider,
                                                        AdminTokenStore tokenStore,
                                                        ObjectMapper objectMapper) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                // 跨域交给 MVC 的 WebConfig（仅 local/dev 生效），此处启用 Security 的 CORS 协作，
                // 否则预检 OPTIONS 请求会先被认证拦下
                .cors(Customizer.withDefaults())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // 无状态：会话状态存在 Redis（AdminTokenStore），不靠 HttpSession
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers(WHITELIST).permitAll()
                        .requestMatchers(INFRA_WHITELIST).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        // 未认证 → 401 + 40001（契约：JWT 缺失/过期/签名错误）
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(response, objectMapper,
                                        CommonErrorCode.UNAUTHORIZED.code(),
                                        CommonErrorCode.UNAUTHORIZED.message(),
                                        HttpServletResponse.SC_UNAUTHORIZED))
                        // 已认证但越权 → 403 + 40021（契约：@PreAuthorize 权限不足）
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(response, objectMapper,
                                        CommonErrorCode.FORBIDDEN.code(),
                                        CommonErrorCode.FORBIDDEN.message(),
                                        HttpServletResponse.SC_FORBIDDEN)))
                .addFilterBefore(new JwtAuthFilter(tokenProvider, tokenStore, objectMapper),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** 写出统一响应体（含 traceId 与响应头），保证 401/403 与业务响应的结构一致。 */
    private void writeError(HttpServletResponse response, ObjectMapper objectMapper,
                           int code, String message, int httpStatus) throws IOException {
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
