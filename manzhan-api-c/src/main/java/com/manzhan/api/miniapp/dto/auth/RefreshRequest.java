package com.manzhan.api.miniapp.dto.auth;

import jakarta.validation.constraints.NotBlank;

/**
 * API-C-002 刷新令牌请求体。
 *
 * @param refreshToken 刷新令牌（JWT，{@code typ = REFRESH}；<b>一次性</b>，用后立即作废）
 */
public record RefreshRequest(
        @NotBlank(message = "缺少刷新令牌")
        String refreshToken) {
}