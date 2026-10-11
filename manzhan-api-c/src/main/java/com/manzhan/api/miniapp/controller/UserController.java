package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.user.UpdateProfileRequest;
import com.manzhan.api.miniapp.dto.user.UserPhoneRequest;
import com.manzhan.api.miniapp.dto.user.UserPhoneVo;
import com.manzhan.api.miniapp.dto.user.UserSignupRemindRequest;
import com.manzhan.api.miniapp.dto.user.UserSignupRemindVo;
import com.manzhan.api.miniapp.dto.user.UserProfileVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.api.miniapp.service.UserPhoneService;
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
import org.springframework.web.bind.annotation.PostMapping;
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
    private final UserPhoneService userPhoneService;

    public UserController(UserAccountService userAccountService,
                          UserPhoneService userPhoneService) {
        this.userAccountService = userAccountService;
        this.userPhoneService = userPhoneService;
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

    /**
     * API-C-105：报名进度提醒设置（订阅消息授权状态记录，契约 §6）。
     *
     * <p>幂等：重复提交同一状态无副作用。
     */
    @PutMapping("/signup-remind")
    @Operation(summary = "设置报名进度提醒",
            description = "需登录；记录订阅消息授权状态；Redis 不可用时报错（不静默成功）")
    public R<UserSignupRemindVo> signupRemind(@Valid @RequestBody UserSignupRemindRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        boolean enabled = userAccountService.setSignupRemind(userId, request.enabled());
        return R.ok(new UserSignupRemindVo(enabled));
    }

    /**
     * API-C-117：绑定手机号（微信手机号快捷验证，密文存储，契约 §6 P2）。
     *
     * <p>传入的是微信<b>一次性 code</b> 而不是手机号本身：手机号若由前端明文上传，
     * 任何人都能调本接口给自己绑任意号码（等于没有验证）。
     * code 只能由真机小程序经用户授权后取得，且 5 分钟内有效。
     *
     * <p>⚠️ <b>主体限制</b>：该微信接口仅对<b>非个人主体</b>小程序开放。
     * 本项目为个人主体，真机调用会被微信拒绝并转为业务异常，
     * <b>不会</b>写入任何假手机号。
     */
    @PostMapping("/phone")
    @Operation(summary = "绑定手机号",
            description = "需登录；传微信一次性 code（非明文手机号）；返回脱敏手机号；"
                    + "明文经 AES 加密落库，同时存摘要与脱敏串")
    public R<UserPhoneVo> bindPhone(@Valid @RequestBody UserPhoneRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(new UserPhoneVo(userPhoneService.bindPhone(userId, request.code())));
    }

    /**
     * API-C-118：账号注销（合规预留，契约 §6 P2）。
     *
     * <p><b>只置 {@code CANCELLED}，不删除任何历史数据</b>：订单与退款记录有财务举证义务。
     * 幂等：重复提交无副作用。
     */
    @PostMapping("/cancel")
    @Operation(summary = "注销账号",
            description = "需登录；仅置 CANCELLED 不删数据；幂等")
    public R<Boolean> cancelAccount() {
        Long userId = CSecurityUtils.currentUserId();
        userAccountService.cancelAccount(userId);
        return R.ok(true);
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