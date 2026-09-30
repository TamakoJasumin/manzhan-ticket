package com.manzhan.api.admin.dto.auth;

import com.manzhan.domain.admin.model.MenuNode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * API-AUTH-02 登录响应体。
 *
 * <p>与 API-AUTH-04（profile）的区别：登录多返回 {@code token} / {@code tokenType} / {@code expiresIn}
 * 并把身份信息收在 {@code adminInfo} 内；profile 把身份信息平铺在 data 顶层。
 * 这个差异来自契约原文，不是笔误，故两处各自建 DTO 而不复用。
 *
 * <p>{@code refreshToken} / {@code refreshExpiresIn} 为续期改造新增：access token 过期前，
 * 前端凭 refreshToken 调 {@code POST /auth/refresh} 静默换新，不再强制重新登录。
 */
@Schema(description = "管理员登录响应")
public record LoginResponse(

        @Schema(description = "JWT（access token）")
        String token,

        @Schema(description = "固定 Bearer")
        String tokenType,

        @Schema(description = "access token 有效期（秒）")
        long expiresIn,

        @Schema(description = "刷新令牌（用于静默续期，默认 7 天；登出/改密后失效）")
        String refreshToken,

        @Schema(description = "刷新令牌有效期（秒）")
        long refreshExpiresIn,

        @Schema(description = "管理员基本信息")
        AdminInfoDto adminInfo,

        @Schema(description = "角色编码数组")
        List<String> roles,

        @Schema(description = "权限标识数组；超管为 [\"*\"]")
        List<String> perms,

        @Schema(description = "导航菜单树")
        List<MenuNode> menus) {
}
