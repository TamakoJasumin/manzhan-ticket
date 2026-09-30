package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * POST /auth/refresh 请求体（用 refreshToken 换发新的 access token）。
 *
 * <p>前端兼容两种下发方式：响应体 {@code data.refreshToken}（localStorage）
 * 或 httpOnly Cookie。当前实现采用响应体方案，前端从 body 回传；
 * 若后续切换 Cookie 方案，后端忽略 body 改读 Cookie 即可，字段保留不影响。
 */
@Schema(description = "刷新令牌请求")
public record RefreshTokenRequest(

        @NotBlank(message = "refreshToken 不能为空")
        @Schema(description = "登录时下发的刷新令牌")
        String refreshToken) {
}
