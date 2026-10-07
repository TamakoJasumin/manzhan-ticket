package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.user.UpdateProfileRequest;
import com.manzhan.api.miniapp.dto.user.UserProfileVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.error.CUserErrorCode;
import com.manzhan.domain.user.model.UserProfileView;
import com.manzhan.domain.user.service.UserAccountService;
import com.manzhan.common.error.BizException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前用户资料接口（契约 §5.1 API-C-003 / 004，需登录）。
 *
 * <p><b>userId 一律由 {@link CSecurityUtils} 解析后作为参数传给领域层</b>，
 * 领域层不读 SecurityContextHolder（ARCHITECTURE-C-EXPANSION §4）。
 *
 * <p><b>为什么本类要额外查一次 User</b>：契约要求返回 {@code status}，
 * 而 domain 的 {@link UserProfileView} 刻意不带它 —— 该视图是「给前端看的资料」，
 * 账号状态属于访问控制语义，混进去会让资料接口的字段随风控策略变化而漂移。
 * 这里显式查一次并单独映射，边界更清楚。
 */
@RestController
@RequestMapping("/api/user")
@Tag(name = "用户资料", description = "获取与更新当前登录用户的资料")
public class UserController {

    private final UserAccountService userAccountService;

    public UserController(UserAccountService userAccountService) {
        this.userAccountService = userAccountService;
    }

    /** API-C-003：获取当前用户资料。 */
    @GetMapping("/profile")
    @Operation(summary = "获取用户资料",
            description = "返回展示 ID / 昵称 / 头像 / 手机号脱敏 / 账号状态 / 实名状态与条数")
    public R<UserProfileVo> profile() {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(toVo(userAccountService.profile(userId), userAccountService.requireUser(userId)));
    }

    /**
     * API-C-004：更新昵称 / 头像。
     *
     * <p>空提交（两字段都没传）返回 40015 —— 契约要求「至少传一个」，
     * 静默成功会让前端的保存按钮表现为「点了没反应」。
     */
    @PutMapping("/profile")
    @Operation(summary = "更新用户资料",
            description = "昵称 1-64 字符（支持 emoji）、头像地址 ≤512 且须为 http(s)；至少传一个")
    public R<UserProfileVo> updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        if (request.isEmpty()) {
            throw new BizException(CUserErrorCode.PROFILE_INVALID);
        }
        Long userId = CSecurityUtils.currentUserId();
        UserProfileView view = userAccountService.updateProfile(userId,
                request.nickname(), request.avatarUrl());
        return R.ok(toVo(view, userAccountService.requireUser(userId)));
    }

    /** domain 视图 → 契约 VO（补 {@code status}）。 */
    private UserProfileVo toVo(UserProfileView view, User user) {
        return new UserProfileVo(
                view.userId(),
                view.userNo(),
                view.nickname(),
                view.avatarUrl(),
                view.phoneMask(),
                user.getStatus(),
                view.realnameVerified(),
                view.realnameCount(),
                view.lastLoginAt());
    }
}