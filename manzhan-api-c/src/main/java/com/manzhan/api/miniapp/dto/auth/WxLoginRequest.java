package com.manzhan.api.miniapp.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * API-C-001 微信登录请求体。
 *
 * <p>{@code code} 是 {@code wx.login()} 返回的临时凭证（5 分钟有效、一次性），
 * 服务端用 {@code WxAuthProvider#code2Session} 换 openid。
 *
 * @param code 临时登录凭证（非空，长度 ≤ 128）
 */
public record WxLoginRequest(
        @NotBlank(message = "缺少微信登录凭证")
        @Size(max = 128, message = "登录凭证长度不合法")
        String code) {
}