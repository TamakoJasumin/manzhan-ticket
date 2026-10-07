package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.auth.LoginResponse;
import com.manzhan.api.miniapp.dto.auth.RefreshRequest;
import com.manzhan.api.miniapp.dto.auth.WxLoginRequest;
import com.manzhan.api.miniapp.security.CJwtTokenProvider;
import com.manzhan.api.miniapp.security.CRefreshTokenStore;
import com.manzhan.api.miniapp.security.CSessionStore;
import com.manzhan.api.miniapp.security.CUserPrincipal;
import com.manzhan.api.miniapp.security.RateLimitSupport;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.integration.wx.WxAuthProvider;
import com.manzhan.domain.integration.wx.WxSession;
import com.manzhan.domain.user.error.CUserErrorCode;
import com.manzhan.domain.user.model.LoginResult;
import com.manzhan.domain.user.model.WxLoginCommand;
import com.manzhan.domain.user.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * 认证接口（契约 §5.1 API-C-001 / 002，免登录白名单）。
 *
 * <p><b>本类是「Web 层编排 + 领域层执行」的典型</b>：自己不做任何业务判断
 * （用户 upsert、封禁校验全在 {@link UserAccountService}），
 * 只负责把「微信 code → 令牌」这段编排串起来。
 *
 * <p><b>令牌生命周期</b>：
 * <ul>
 *   <li>access：JWT {@code typ=ACCESS} + Redis 会话 {@code c:session:{userId}}（可吊销）；</li>
 *   <li>refresh：JWT {@code typ=REFRESH} + Redis {@code c:refresh:{jti}}（<b>一次性</b>，
 *       {@link CRefreshTokenStore#consume} 内部做「校验 + 立即删除」，
 *       故旧 refreshToken 复用必失败 → 40014，强制前端重新登录）。</li>
 * </ul>
 *
 * <p><b>为什么登录要限流</b>：本端点免鉴权，若不限流则可被用来枚举 code
 * 或单纯打满微信 code2session 配额。契约「同 IP 20 次/分钟」。
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "认证", description = "微信登录与令牌刷新（免登录白名单）")
public class AuthController {

    /** 登录限流场景名（与 {@code c:limit:*} 命名空间对齐）。 */
    private static final String SCENE_LOGIN = "login";

    /** 契约 §5.1 API-C-001：同 IP 20 次/分钟。 */
    private static final int LOGIN_LIMIT_PER_IP = 20;

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(1);

    private final WxAuthProvider wxAuthProvider;
    private final UserAccountService userAccountService;
    private final CJwtTokenProvider tokenProvider;
    private final CSessionStore sessionStore;
    private final CRefreshTokenStore refreshTokenStore;
    private final RateLimitSupport rateLimitSupport;

    public AuthController(WxAuthProvider wxAuthProvider,
                          UserAccountService userAccountService,
                          CJwtTokenProvider tokenProvider,
                          CSessionStore sessionStore,
                          CRefreshTokenStore refreshTokenStore,
                          RateLimitSupport rateLimitSupport) {
        this.wxAuthProvider = wxAuthProvider;
        this.userAccountService = userAccountService;
        this.tokenProvider = tokenProvider;
        this.sessionStore = sessionStore;
        this.refreshTokenStore = refreshTokenStore;
        this.rateLimitSupport = rateLimitSupport;
    }

    /**
     * API-C-001：微信登录（{@code wx.login()} code → openid → 双令牌）。
     *
     * <p>四步：① 同 IP 限流；② code2Session 换 openid；
     * ③ 按 openid upsert 用户（<b>由领域层做封禁 / 注销校验</b>）；
     * ④ 签发 access + refresh 并落 Redis 会话。
     */
    @PostMapping("/wx-login")
    @Operation(summary = "微信登录",
            description = "code 换 openid 并签发双令牌；同 IP 20 次/分钟；返回用户概要与实名状态")
    public R<LoginResponse> wxLogin(@Valid @RequestBody WxLoginRequest request,
                                    HttpServletRequest servletRequest) {
        rateLimitSupport.check(SCENE_LOGIN, clientIp(servletRequest),
                LOGIN_LIMIT_PER_IP, LOGIN_WINDOW);

        // ② 换 openid（失败由 WxAuthProvider 抛 40011）
        WxSession session = wxAuthProvider.code2Session(request.code());
        // ③ upsert 用户 + 校验账号可用性
        LoginResult login = userAccountService.login(
                new WxLoginCommand(session.openid(), session.unionid()));
        // ④ 签发令牌
        return R.ok(issueTokens(login, true));
    }

    /**
     * API-C-002：刷新令牌（<b>一次性轮换</b>）。
     *
     * <p><b>不复用 {@link #issueTokens} 的会话写入</b>：刷新时
     * access 会话<b>续期</b>（{@code touch}）而非新建，否则每次刷新都在 Redis 留一条
     * 悬挂会话；而 refresh 的 {@code jti} 必须是<b>新的</b>，否则旧令牌仍有效，
     * 「一次性轮换」就形同虚设。
     */
    @PostMapping("/refresh")
    @Operation(summary = "刷新令牌",
            description = "用 refreshToken 换新的一对令牌；旧 refreshToken 立即失效（一次性）")
    public R<LoginResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        CJwtTokenProvider.RefreshTicket ticket = tokenProvider.parseRefresh(request.refreshToken());
        // ★ 必须判空：parseRefresh 对「签名不匹配 / 格式非法 / typ 不是 REFRESH /
        //   缺 claim」一律返回 null（内部已 catch JwtException）。若直接解引用，
        //   一个被截断或乱写的 refreshToken 就会触发 NPE → 500，
        //   而契约 API-C-002 要求这种情况返回 40014「登录状态已失效」。
        if (ticket == null) {
            throw new BizException(CUserErrorCode.REFRESH_INVALID);
        }
        // 一次性消费：内部「校验 + 删除」，失败即 40014
        if (!refreshTokenStore.consume(ticket.userId(), ticket.jti())) {
            throw new BizException(CUserErrorCode.REFRESH_INVALID);
        }
        // 账号仍可用？（期间被封禁 / 注销时刷新必须失败，否则用户能靠刷新绕过封禁）
        userAccountService.requireTradeAllowed(ticket.userId());

        String accessToken = tokenProvider.createAccess(ticket.userId(), ticket.openid());
        CUserPrincipal principal = tokenProvider.parseAccess(accessToken);
        sessionStore.create(ticket.userId(), principal.jti(), tokenProvider.accessTtl());

        String refreshToken = tokenProvider.createRefresh(ticket.userId(), ticket.openid());
        String newJti = tokenProvider.parseRefresh(refreshToken).jti();
        refreshTokenStore.create(ticket.userId(), newJti, tokenProvider.refreshTtl());

        return R.ok(LoginResponse.ofRefresh(accessToken, refreshToken,
                tokenProvider.accessTtl().toSeconds()));
    }

    // ==================== 内部 ====================

    /** 签发一对令牌并落 Redis 会话。 */
    private LoginResponse issueTokens(LoginResult login, boolean includeUserInfo) {
        String accessToken = tokenProvider.createAccess(login.userId(), login.openid());
        CUserPrincipal principal = tokenProvider.parseAccess(accessToken);
        sessionStore.create(login.userId(), principal.jti(), tokenProvider.accessTtl());

        String refreshToken = tokenProvider.createRefresh(login.userId(), login.openid());
        String refreshJti = tokenProvider.parseRefresh(refreshToken).jti();
        refreshTokenStore.create(login.userId(), refreshJti, tokenProvider.refreshTtl());

        LoginResponse.UserBrief brief = includeUserInfo
                ? new LoginResponse.UserBrief(login.userId(), login.userNo(),
                login.profile() == null ? null : login.profile().nickname(),
                login.profile() == null ? null : login.profile().avatarUrl())
                : null;
        return LoginResponse.ofLogin(accessToken, refreshToken,
                tokenProvider.accessTtl().toSeconds(),
                login.isNewUser(), Boolean.TRUE.equals(login.realnameVerified()), brief);
    }

    /** 取客户端 IP（取不到时降级为 {@code "-"}，限流维度退化为全局共享一个桶）。 */
    private String clientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isBlank() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        return ip == null || ip.isBlank() ? "-" : ip.split(",")[0].trim();
    }
}