package com.manzhan.api.miniapp.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.api.miniapp.security.CJwtAuthFilter;
import com.manzhan.api.miniapp.security.CJwtTokenProvider;
import com.manzhan.api.miniapp.security.CSessionStore;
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
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * C 端 Spring Security 配置（双体系中的「C 端那一套」）。
 *
 * <p>与管理端的隔离方式（ARCHITECTURE.md §4 四重保障）：本配置只存在于
 * {@code manzhan-api-c} 模块，管理端有自己的过滤链；主体表不同（{@code user} vs
 * {@code admin_user}）、密钥不同（{@code jwt.c.secret} ≠ {@code jwt.admin.secret}）、
 * Redis 前缀不同（{@code c:} vs {@code admin:}）—— 两端令牌互不通用。
 *
 * <p>放行清单（契约 §4「需登录」列）：登录 / 刷新 / 支付回调 / 探活 / 接口文档，
 * 其余一律要求认证。
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(CJwtProperties.class)
public class SecurityConfig {

    /**
     * 无需认证的 C 端接口（契约「鉴权」列标注「免登录（白名单）」的全部接口）。
     *
     * <p><b>⚠️ 必须带 HTTP 方法，不能只写路径</b>（2026-10-06 修正）：
     * {@code requestMatchers("/api/events/{id}/messages")} 只按<b>路径</b>匹配，
     * <b>不看 HTTP 方法</b> —— 而 {@code API-C-031 留言列表(GET，免登录)} 与
     * {@code API-C-032 发布留言(POST，需登录)} <b>共用同一路径</b>。
     * 只写路径会让 <b>POST 也被放行</b>，等于<b>把「发留言」变成免登录</b>
     * —— 任何人都能匿名刷留言、绕过封禁与频控。
     * 故本白名单拆成 {@link #PUBLIC_GET_PATHS}（浏览）与 {@link #PUBLIC_POST_PATHS}
     * （认证 / 回调）两组，并在 {@code authorizeHttpRequests} 里<b>逐组带 {@code HttpMethod}</b> 声明，
     * 让「浏览公开 / 发布需登录」在同一路径上被框架层正确区分，
     * <b>而不是依赖每个 Controller 都记得调 {@code CSecurityUtils.currentUserId()}</b>。
     *
     * <p>放行清单与契约「鉴权」列<b>逐条对应</b>（共 11 条）：
     * <ul>
     *   <li>{@code POST /api/auth/wx-login}（001）、{@code POST /api/auth/refresh}（002）；</li>
     *   <li>{@code POST /api/pay/notify}（019）—— 微信服务器回调，
     *       不携带也不应携带 C 端 JWT，真实性由平台证书验签保证；</li>
     *   <li>{@code GET /api/events}（005）、{@code GET /api/events/{id}}（006）、
     *       {@code GET /api/events/{id}/sessions}（007）、
     *       {@code GET /api/events/{id}/ticket-types}（008）；</li>
     *   <li>{@code GET /api/events/{id}/signup-items}（023）；</li>
     *   <li>{@code GET /api/events/{id}/venue-map}（120）—— <b>2026-10-28 新增</b>，
     *       活动详情页「导航」按钮的坐标来源；详情页本身免登录，它也必须免登录；</li>
     *   <li>{@code GET /api/events/{id}/messages}（031）——
     *       <b>只有 GET</b>；同路径的 POST（032）仍需登录；</li>
     *   <li>{@code GET /api/cms/config}（114）、{@code GET /api/cms/agreement}（115）——
     *       <b>2026-10-09 新增</b>，协议与客服方式属合规/可达性要求，未登录也须可读；
 *       <br>{@code GET /api/dict}（117）、{@code GET /api/dict/{dictCode}}（116）——
     *       <b>2026-10-13 新增</b>，字典是前端文案的统一来源，游客首屏同样需要。</li>
     * </ul>
     *
     * <p>其余接口一律 {@code authenticated()}。
     */
    /**
     * 免登录白名单：<b>浏览类（GET）</b>。
     *
     * <p>对应契约 API-C-005/006/007/008（活动列表 / 详情 / 场次 / 票种）、
     * API-C-023（报名项目）、API-C-031（留言列表）、
     * API-C-114/115（客服配置 / 协议文案，<b>2026-10-09 解除 B2 时新增</b>）。
     *
     * <p><b>★ 刻意逐条带 {@link HttpMethod} 声明</b>：{@code requestMatchers(String...)}
     * <b>只按路径匹配、不看 HTTP 方法</b>，而 API-C-031（GET，免登录）与
     * API-C-032（POST，需登录）<b>共用 {@code /api/events/{id}/messages} 同一路径</b>。
     * 只写路径会让 POST 也被放行 —— 等于把「发留言」变成免登录，
     * 任何人可匿名刷留言、绕过敏感词拦截与频控。
     */
    private static final String[] PUBLIC_GET_PATHS = {
            "/api/events",
            "/api/events/{id}",
            "/api/events/{id}/sessions",
            "/api/events/{id}/ticket-types",
            "/api/events/{id}/signup-items",
            // API-C-120 场馆地图 / 导航（2026-10-28 启用，原 §6 P2「待确认」事项 Q14 已裁决）。
            // ★ 为什么必须免登录：它能到达的唯一入口是活动详情页，而详情页（C-006）
            //   本身就是免登录的 —— 游客看得见「国家会展中心 · 崧泽大道 333 号」，
            //   却因为没登录点不动「导航」，这是同一屏内的自相矛盾。
            //   前端 services/event.js#venueMap 亦显式 skipAuth（纵深防御）。
            // ★ 安全前提：只读、只吐 venue / address / longitude / latitude / located
            //   五个字段（全部来自 event 表的公开展示列，与 C-006 同源），不含任何
            //   用户数据；且该路径下不存在任何写端点（唯一写入方是管理端 PUT /event/{id}）。
            // ★ 坐标只对「已上架」活动有意义，但本端点不做状态过滤 —— 与 C-006 同口径
            //   （详情本身就对 DRAFT 可见性由服务层判定），避免出现「详情能看、地图 404」。
            "/api/events/{id}/venue-map",
            // API-C-031 留言列表（免登录）。★ 仅 GET；同路径的 POST（032）仍需登录
            "/api/events/{id}/messages",
            // API-C-114 / C-115 内容配置（客服配置 / 协议文案，B2 解除）。
            // ★ 为什么这两个必须免登录：协议与客服方式是**合规与基础可达性**要求，
            //   未登录用户同样需要能看到（「我的」页入口在未登录时依然展示）。
            //   ★ 安全前提：CmsController 只读且只暴露 ENABLED 配置，分组白名单
            //   排除 AGREEMENT/AUDIT/PAY（见 CmsService#C_PUBLIC_GROUPS），
            //   故免登录<b>不会</b>泄露敏感配置；且该路径下不存在任何写端点。
            "/api/cms/config",
            "/api/cms/agreement",
            // API-C-101 推广位（2026-10-10 补齐 C 端读出口）。
            // ★ 为什么必须免登录：游客首页必需 —— 契约「鉴权」列标注免登录（白名单），
            //   且前端 services/event.js#banners 显式 skipAuth（纵深防御）；
            //   若不放行，游客打开首页即 401，被 app.js 全局出口误弹登录页。
            //   ★ 安全前提：BannerController 只读且只暴露 ONLINE 状态的 Banner
            //   （过滤在 PublicBannerService#list 内完成），该路径下不存在任何写端点
            //   （写入唯一入口在管理端 /api/admin/cms）。
            "/api/banners",
            // API-C-116 / C-125 通用字典（2026-10-13 随字典实装由「需登录」改为免登录）。
            // ★ 为什么必须免登录：小程序首屏的首页 / 活动列表 / 活动详情都要按
            //   event_status / ticket_status / signup_item_status 渲染文案，
            //   要求登录意味着**游客第一屏全是原始枚举值**（ON_SALE 而不是「已上架」）。
            //   与 /api/cms/config、/api/banners 放行的理由同源：未登录用户同样需要看懂页面。
            // ★ 安全前提：字典是纯展示元数据（label / sort / 标签色），不含 remark /
            //   isSystem 等内部字段，也不含任何用户数据；且 DictController **只有 GET、
            //   没有写端点**（唯一写入口在管理端 /api/admin/system/dicts），
            //   故免登录不扩大任何数据面。
            "/api/dict",
            "/api/dict/**"
    };

    /**
     * 免登录白名单：<b>认证与回调类（POST）</b>。
     *
     * <p>对应契约 API-C-001（微信登录）、API-C-002（刷新令牌）、
     * API-C-019（微信支付回调，「免 JWT」，真实性由 APIv3 平台证书验签保证）。
     */
    private static final String[] PUBLIC_POST_PATHS = {
            "/api/auth/wx-login",
            "/api/auth/refresh",
            "/api/pay/notify"
    };

    /**
     * 免登录白名单：<b>图片资源（与管理端同口径，2026-10-10 补齐 C 端）</b>。
     *
     * <p><b>为什么必须放行</b>：小程序 {@code <image src>} 发起的请求
     * <b>不携带 Authorization 头</b>，一旦要求登录态必然 401 → 首页 / 详情页一片裂图。
     * V16 迁移把图片列统一成了两类站内路径，两类的鉴权口径分述如下：
     *
     * <ul>
     *   <li>{@code /demo/{family}/{key}.svg}（V14/V15 演示种子经服务端翻译的形态）：
     *       物理文件在 {@code manzhan-common} 的 {@code static/demo/**}，两端同 jar
     *       同路径都能出。<b>只放行图片扩展名、不整段放行 {@code /**}</b>：
     *       {@code classpath:/static} 将来会放进 swagger 资源、模板、图标，
     *       整段放行等于把「谁往 jar 里塞了什么」变成安全边界。</li>
     *   <li>{@code /api/public/file/**}（管理端 / C 端上传的公开图，头像 / 封面 / banner）：
     *       由 {@code com.manzhan.common.storage.PublicFileController} 提供，
     *       <b>注册在两个应用里</b>。整段放行是安全的：bizType 白名单
     *       （avatar/cover/banner）与扩展名白名单已在控制器内<b>方法级</b>判定并统一 404，
     *       身份证件类（signup/pass_apply）根本不走这个入口。</li>
     * </ul>
     *
     * <p>⚠️ 与管理端 {@code SecurityConfig#DEMO_IMAGE_WHITELIST + PUBLIC_FILE_WHITELIST}
     * 必须<b>逐条保持一致</b>，否则又会出现「管理端有图、小程序裂图」这类跨端口偏差。
     */
    private static final String[] PUBLIC_IMAGE_PATHS = {
            "/demo/*/*.svg",
            "/demo/*/*.png",
            "/demo/*/*.jpg",
            "/demo/*/*.jpeg",
            "/demo/*/*.webp",
            "/api/public/file/**"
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
    public SecurityFilterChain cSecurityFilterChain(HttpSecurity http,
                                                    CJwtTokenProvider tokenProvider,
                                                    CSessionStore sessionStore,
                                                    ObjectMapper objectMapper) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                // 跨域交给 MVC 的 WebConfig（仅 local/dev 生效），此处启用 Security 的 CORS 协作，
                // 否则预检 OPTIONS 请求会先被认证拦下
                .cors(Customizer.withDefaults())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // 无状态：会话状态存在 Redis（CSessionStore），不靠 HttpSession
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // ★ 免登录放行：必须带 HttpMethod，理由见 PUBLIC_GET_PATHS 注释
                        .requestMatchers(HttpMethod.GET, PUBLIC_GET_PATHS).permitAll()
                        .requestMatchers(HttpMethod.POST, PUBLIC_POST_PATHS).permitAll()
                        // ★ 图片资源免登录（<image src> 不携带 JWT），理由见 PUBLIC_IMAGE_PATHS
                        .requestMatchers(PUBLIC_IMAGE_PATHS).permitAll()
                        .requestMatchers(INFRA_WHITELIST).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        // 未认证 → 401 + 40001（契约 §3.2：JWT 缺失/过期/签名错误/会话已失效）
                        .authenticationEntryPoint((request, response, ex) ->
                                writeError(response, objectMapper,
                                        CommonErrorCode.UNAUTHORIZED.code(),
                                        CommonErrorCode.UNAUTHORIZED.message(),
                                        HttpServletResponse.SC_UNAUTHORIZED))
                        // 已认证但越权（资源归属校验失败）→ 403 + 40003（契约 §3.2）
                        .accessDeniedHandler((request, response, ex) ->
                                writeError(response, objectMapper,
                                        CommonErrorCode.ACCESS_DENIED.code(),
                                        CommonErrorCode.ACCESS_DENIED.message(),
                                        HttpServletResponse.SC_FORBIDDEN)))
                .addFilterBefore(new CJwtAuthFilter(tokenProvider, sessionStore, objectMapper),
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
