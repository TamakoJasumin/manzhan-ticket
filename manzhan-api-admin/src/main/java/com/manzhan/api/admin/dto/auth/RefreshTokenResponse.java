package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * POST /auth/refresh 响应体（契约第四节）。
 *
 * <p>启用 refresh token 轮换：每次刷新下发新的 refreshToken，
 * 旧的一次性作废（复用即 40015），前端用新值覆盖旧值。
 */
@Schema(description = "刷新令牌响应")
public record RefreshTokenResponse(

        @Schema(description = "新的 access token")
        String token,

        @Schema(description = "access token 有效期（秒）")
        long expiresIn,

        @Schema(description = "轮换下发的新刷新令牌（覆盖旧值）")
        String refreshToken,

        @Schema(description = "刷新令牌有效期（秒）")
        long refreshExpiresIn) {
}
