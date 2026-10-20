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

    /** 无需认证的接口（契约 §4：/auth/login、/auth/captcha、/auth/refresh 放行） */
    private static final String[] WHITELIST = {
            "/api/admin/auth/captcha",
            "/api/admin/auth/login",
            "/api/admin/auth/refresh",
            /**
             * 安卓值班台的版本检查（APP-01）。
             *
             * <p><b>必须放行</b>：强制升级要在<b>登录之前</b>生效。若它要求登录态，
             * 旧版本客户端会先撞一个跑不通的登录页 —— 用户看到的是「登录失败」
             * 而不是「请升级」，现场只会当成密码问题反复重试。
             * 返回内容只有版本号与下载地址，不含任何业务数据，匿名可读是安全的。
             */
            "/api/admin/app/version"
    };

    /**
     * 上传目录中「图片」的匿名下载（个人中心头像、活动封面等）。
     *
     * <p>浏览器 {@code <img src>} 发起的请求**不会携带 Authorization 头**，
     * 若这些图片也必须鉴权，页面上必然是破图。文件名由服务端生成的 uuid 构成，不可枚举；
     * 不含 html/svg，无存储型 XSS 风险。pdf 与导出文件仍要求登录。
     *
     * <p>仅两段形状（{@code {yyyyMM}/{file}}，管理端自上传产物）。上传白名单本身只含
     * jpg/jpeg/png/gif/webp/pdf，这里再排除 pdf。
     *
     * <p><b>C 端上传的公开图片不在此清单里</b>：它们走
     * {@code com.manzhan.common.storage.PublicFileController}（{@code /api/public/file/**}），
     * 那个端点<b>注册在两个应用里</b>（小程序连 C 端 :8080、管理端连 :8081），
     * 且内部按 {@code ImagePolicy} 判定 bizType + 扩展名，见 {@link #PUBLIC_FILE_WHITELIST}。
     */
    private static final String[] PUBLIC_IMAGE_WHITELIST = {
            "/api/admin/common/download/*/*.jpg",
            "/api/admin/common/download/*/*.jpeg",
            "/api/admin/common/download/*/*.png",
            "/api/admin/common/download/*/*.gif",
            "/api/admin/common/download/*/*.webp"
    };

    /**
     * 公开图片端点（{@code PublicFileController}）。
     *
     * <p>放行整段 {@code /**} 而非按扩展名枚举：bizType 白名单（avatar/cover/banner）
     * 与扩展名白名单已经在控制器里<b>方法级</b>判定并统一返回 404，
     * 在这里再枚举一遍只会引入「控制器放行了、白名单漏了」这种偏差 ——
     * 漏项的后果正是本次修复的那类隐蔽故障（接口正常、浏览器 401/403 裂图）。
     */
    private static final String[] PUBLIC_FILE_WHITELIST = {
            "/api/public/file/**"
    };

    /**
     * 演示图片静态资源（{@code manzhan-common} 的 {@code static/demo/**}）。
     *
     * <p>只放行三个目录下的图片扩展名，不整段放行 {@code /**}：
     * {@code classpath:/static} 下将来会陆续放进别的东西（swagger 资源、模板、图标），
     * 整段放行等于把「谁往 jar 里塞了什么」变成安全边界的一部分。
     */
    private static final String[] DEMO_IMAGE_WHITELIST = {
            "/demo/*/*.svg",
            "/demo/*/*.png",
            "/demo/*/*.jpg",
            "/demo/*/*.jpeg",
            "/demo/*/*.webp"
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

    /**
     * 本地存储的<b>签名 URL</b>下载（2026-06 新增，对应 {@code LocalFileController}）。
     *
     * <p><b>为什么免鉴权是安全的</b>：凭证就是 URL 本身 ——
     * {@code LocalFileStorage#verifySignature} 校验 HMAC-SHA256 签名与过期时间戳，
     * 校验用常量时间比较。签名由服务端用 {@code manzhan.storage.sign-key} 生成，
     * 该密钥不出服务器；且 TTL ≤ 30 分钟（契约 API-SIG-09「有效期 ≤ 30 分钟」）。
     *
     * <p><b>为什么必须免鉴权</b>：契约把 {@code downloadUrl} 直接下发给前端，
     * 前端要能放进 {@code <img src>} 或 {@code window.open} 预览 ——
     * 这些请求<b>不携带 Authorization 头</b>。若同时要求登录态，
     * 签名 URL 的「可脱机使用」价值就完全丧失（等价于又变回站内路径）。
     *
     * <p><b>为什么放行整段 {@code /**} 而不按扩展名收窄</b>：
     * 报名材料含 pdf / jpg 多种类型（且未来可能有其它类型），
     * 按扩展名枚举白名单必然漏项 —— 漏项的后果是「接口返回成功但预览 401」，
     * 正是本次修复的那类隐蔽故障。范围由「必须持有有效签名」严格约束，
     * 不依赖路径形状，故整段放行是安全且不易漏的。
     */
    private static final String[] SIGNED_FILE_WHITELIST = {
            "/api/admin/common/file/**"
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
                        .requestMatchers(PUBLIC_IMAGE_WHITELIST).permitAll()
                        .requestMatchers(PUBLIC_FILE_WHITELIST).permitAll()
                        .requestMatchers(DEMO_IMAGE_WHITELIST).permitAll()
                        .requestMatchers(SIGNED_FILE_WHITELIST).permitAll()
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
