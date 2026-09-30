package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.auth.ChangePasswordRequest;
import com.manzhan.api.admin.dto.auth.LoginLogItem;
import com.manzhan.api.admin.dto.auth.LoginRequest;
import com.manzhan.api.admin.dto.auth.LoginResponse;
import com.manzhan.api.admin.security.AdminPrincipal;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.service.AdminLoginService;
import com.manzhan.api.admin.service.CaptchaService;
import com.manzhan.api.admin.util.RequestUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.model.AdminProfile;
import com.manzhan.domain.admin.service.AdminAuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 认证与身份（契约 §5.1，ADM-A01/A02）。
 *
 * <p>六个接口中 {@code /captcha} 与 {@code /login} 在 Security 白名单内，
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

    public AuthController(CaptchaService captchaService,
                          AdminLoginService adminLoginService,
                          AdminAuthService adminAuthService) {
        this.captchaService = captchaService;
        this.adminLoginService = adminLoginService;
        this.adminAuthService = adminAuthService;
    }

    /** API-AUTH-01 获取图形验证码（放行）。 */
    @GetMapping("/captcha")
    @Operation(summary = "获取图形验证码", description = "返回 uuid + base64 图片；验证码一次性，有效期默认 5 分钟")
    public R<CaptchaService.Captcha> captcha() {
        return R.ok(captchaService.generate());
    }

    /** API-AUTH-02 登录（放行）。 */
    @PostMapping("/login")
    @Operation(summary = "管理员登录", description = "账号 + 密码 + 图形验证码；成功签发 JWT 并返回角色、权限集合与菜单树")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                  HttpServletRequest servletRequest) {
        return R.ok(adminLoginService.login(request,
                RequestUtils.clientIp(servletRequest),
                RequestUtils.userAgent(servletRequest)));
    }

    /** API-AUTH-03 登出。幂等：重复登出直接返回成功。 */
    @PostMapping("/logout")
    @Operation(summary = "登出", description = "删除 Redis 会话令牌，令牌立即失效；幂等")
    public R<Void> logout(HttpServletRequest servletRequest) {
        AdminPrincipal principal = SecurityUtils.currentPrincipal();
        adminLoginService.logout(principal.adminId(), principal.username(),
                RequestUtils.clientIp(servletRequest),
                RequestUtils.userAgent(servletRequest));
        return R.ok();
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
        adminAuthService.changePassword(SecurityUtils.currentAdminId(),
                request.oldPassword(), request.newPassword());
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
}
