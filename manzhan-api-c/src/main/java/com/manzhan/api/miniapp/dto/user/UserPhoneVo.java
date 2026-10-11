package com.manzhan.api.miniapp.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 绑定手机号结果（API-C-117）。
 *
 * <p>只回脱敏串 —— 明文手机号既不落日志也不回前端。
 *
 * @param phoneMask 脱敏手机号（如 {@code 138****8000}）
 */
public record UserPhoneVo(
        @Schema(description = "脱敏手机号", example = "138****8000") String phoneMask) {
}
