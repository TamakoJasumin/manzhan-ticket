package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.auth.ChangePasswordRequest;
import com.manzhan.api.admin.dto.auth.LoginLogItem;
import com.manzhan.api.admin.dto.auth.LoginRequest;
import com.manzhan.api.admin.dto.auth.LoginResponse;
import com.manzhan.api.admin.dto.auth.RefreshTokenRequest;
import com.manzhan.api.admin.dto.auth.RefreshTokenResponse;
import com.manzhan.api.admin.dto.auth.SessionListVo;
import com.manzhan.api.admin.dto.auth.UpdateOwnProfileRequest;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.DeviceInfo;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.service.AdminLoginService;
import com.manzhan.api.admin.service.AdminSessionService;
import com.manzhan.api.admin.service.CaptchaService;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.model.AdminProfile;
import com.manzhan.domain.admin.service.AdminAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 认证与身份（契约 §5.1，ADM-A01/A02）。
 *
 * <p>七个接口中 {@code /captcha} 与 {@code /login} 在 Security 白名单内，
 * 其余需要已登录。本类不做权限标识校验（{@code @PreAuthorize}）——
 * 这几个接口都是「操作自己」，权限模型上不需要额外权限点。
 */
@RestController
@RequestMapping("/api/admin/auth")
@Tag(name = "认证与身份", description = "验证码、登录、登出、当前身份、改密、登录记录")
public class AuthController {

    private final CaptchaService captchaService;
    private final AdminLoginService adminLoginService;
    private final AdminAuthService adminAuthService;
    private final AdminSessionService adminSessionService;

    public AuthController(CaptchaService captchaService,
                          AdminLoginService adminLoginService,
                          AdminAuthService adminAuthService,
                          AdminSessionService adminSessionService) {
        this.captchaService = captchaService;
        this.adminLoginService = adminLoginService;
        this.adminAuthService = adminAuthService;
        this.adminSessionService = adminSessionService;
    }

    /** API-AUTH-01 获取图形验证码（放行）。 */
    @GetMapping("/captcha")
    @Operation(summary = "获取图形验证码", description = "返回 uuid + base64 图片；验证码一次性，有效期默认 5 分钟")
    public R<CaptchaService.Captcha> captcha() {
        return R.ok(captchaService.generate());
    }

    /** API-AUTH-02 登录（放行）。 */
    @PostMapping("/login")
    @Operation(summary = "管理员登录",
            description = "账号 + 密码 + 图形验证码；成功签发 JWT 并返回角色、权限集合与菜单树；"
                    + "安卓端可带 X-Device-Id / X-Device-Name / X-App-Version-Code（版本过低返回 40076）")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                  HttpServletRequest servletRequest) {
        return R.ok(adminLoginService.login(request,
                RequestUtils.clientIp(servletRequest),
                RequestUtils.userAgent(servletRequest),
                DeviceInfo.of(servletRequest)));
    }

    /** API-AUTH-03 登出。幂等：重复登出直接返回成功；只吊销当前会话，不影响其他端。 */
    @PostMapping("/logout")
    @Operation(summary = "登出", description = "吊销当前会话的 access 与 refresh 令牌；幂等；其他端会话不受影响")
    public R<Void> logout(HttpServletRequest servletRequest) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        adminLoginService.logout(principal.adminId(), principal.sessionId(), principal.username(),
                RequestUtils.clientIp(servletRequest),
                RequestUtils.userAgent(servletRequest));
        return R.ok();
    }

    /**
     * 刷新令牌（契约第四节，放行）。
     *
     * <p>用 refreshToken 换发新的 access token，采用轮换：旧 refreshToken 一次性作废，
     * 每次下发新值。失败语义：格式错误 → 401/40001；过期 / 已吊销 → 40015；
     * 频控 → 429。不触碰同账号其他活跃会话。
     */
    @PostMapping("/refresh")
    @Operation(summary = "刷新令牌", description = "用 refreshToken 静默换发新的 access token；轮换下发新 refreshToken；按 IP 限流")
    public R<RefreshTokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request,
                                           HttpServletRequest servletRequest) {
        return R.ok(adminLoginService.refresh(request.refreshToken(),
                RequestUtils.clientIp(servletRequest)));
    }

    /**
     * API-AUTH-04 当前管理员信息与权限集合。
     *
     * <p>前端刷新页面 / 路由守卫时调用。身份信息**每次现查**而不缓存在令牌里 ——
     * 这样管理端改了角色或菜单后，用户刷新即生效（契约 ADM-A03：
     * 「权限变更后已登录用户下次请求即生效」）。
     */
    @GetMapping("/profile")
    @Operation(summary = "获取当前管理员信息与权限集合")
    public R<AdminProfile> profile() {
        Long adminId = SecurityUtils.currentAdminId();
        return R.ok(adminAuthService.buildProfile(adminAuthService.requireById(adminId)));
    }

    /** API-AUTH-05 修改本人密码（强制改密场景）。 */
    @PutMapping("/password")
    @Operation(summary = "修改本人密码", description = "新密码 ≥8 位且含字母与数字；成功后清空强制改密标记")
    @OperationLog(module = "认证与身份", action = "修改本人密码", targetType = "admin_user")
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        Long adminId = SecurityUtils.currentAdminId();
        adminAuthService.changePassword(adminId, request.oldPassword(), request.newPassword());
        // 契约：改密后旧 token 被主动吊销（踢全部旧会话），旧令牌下次请求收到 40015
        adminLoginService.revokeAllSessions(adminId);
        return R.ok();
    }

    /**
     * API-AUTH-07 修改本人信息（个人中心）。
     *
     * <p>只改昵称与头像，不加 {@code @PreAuthorize} —— 与 {@code PUT /password}
     * 同一放行口径：「操作自己」不需要任何权限点，登录即可（非超管的运营同样可用）。
     */
    @PutMapping("/profile")
    @Operation(summary = "修改本人信息", description = "仅允许修改昵称与头像；昵称 1-64 字符；avatarUrl 传 null 表示清空头像")
    @OperationLog(module = "认证与身份", action = "修改本人信息", targetType = "admin_user")
    public R<Void> updateProfile(@Valid @RequestBody UpdateOwnProfileRequest request) {
        adminAuthService.updateOwnProfile(SecurityUtils.currentAdminId(),
                request.nickname(), request.avatarUrl());
        return R.ok();
    }

    /** API-AUTH-06 本人登录记录（P1）。 */
    @GetMapping("/login-logs")
    @Operation(summary = "本人登录记录")
    public R<List<LoginLogItem>> loginLogs(@RequestParam(defaultValue = "20") int limit) {
        List<LoginLogItem> items = adminAuthService
                .recentLoginLogs(SecurityUtils.currentAdminId(), limit)
                .stream()
                .map(LoginLogItem::from)
                .toList();
        return R.ok(items);
    }

    // ==================== 在线设备与会话吊销（安卓值班台 P0 · AUTH-10/11/12） ====================
    //
    // 三个接口都「只操作自己」：adminId 一律取当前登录态，请求里只能给「目标 sid」，
    // 而目标 sid 会先在自己的会话索引里查 —— 越权吊销在数据层面不成立。
    // 契约编号见 docs/MOBILE-APP-MVP.md §8.2（原文沿用 AUTH-08/09，与既有 AUTH-08
    // 「POST /auth/refresh」、AUTH-09「PUT /auth/profile」编号冲突，实际登记为 AUTH-10~12）。

    /** AUTH-10 在线设备列表（含当前会话标记）。 */
    @GetMapping("/sessions")
    @Operation(summary = "在线设备列表",
            description = "当前会话排第一；deviceId/deviceName 来自客户端上报的 X-Device-Id / X-Device-Name；"
                    + "旧会话（本次改造前登录）无元数据时相应字段为 null")
    public R<SessionListVo> sessions() {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        return R.ok(adminSessionService.list(principal.adminId(), principal.sessionId()));
    }

    /**
     * AUTH-11 吊销指定会话（远程下线某台设备）。
     *
     * <p>幂等：目标 sid 已失效 / 不属于当前账号 → 返回 200（{@code revoked=false}）。
     * 当前会话不允许从这里下线（走 {@code POST /auth/logout}）。
     */
    @DeleteMapping("/sessions/{sid}")
    @OperationLog(module = "认证与身份", action = "吊销指定会话", targetType = "admin_session")
    @Operation(summary = "吊销指定会话",
            description = "幂等；当前会话请用登出；吊销后该设备下次请求收到 40015")
    public R<Map<String, Object>> revokeSession(@PathVariable String sid) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        boolean revoked = adminSessionService.revoke(principal.adminId(),
                principal.sessionId(), sid);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("revoked", revoked);
        return R.ok(data);
    }

    /**
     * AUTH-12 吊销除当前会话外的全部会话（「退出其他所有设备」）。
     *
     * <p>返回实际吊销数量，客户端据此提示「已下线 N 台设备」；
     * 0 台也是成功（本来就只有当前一台）。
     */
    @DeleteMapping("/sessions")
    @OperationLog(module = "认证与身份", action = "吊销其他会话", targetType = "admin_session")
    @Operation(summary = "吊销其他所有会话",
            description = "保留当前会话；返回实际吊销数量")
    public R<Map<String, Object>> revokeOtherSessions() {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        int revoked = adminSessionService.revokeOthers(principal.adminId(),
                principal.sessionId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("revoked", revoked);
        return R.ok(data);
    }
}
