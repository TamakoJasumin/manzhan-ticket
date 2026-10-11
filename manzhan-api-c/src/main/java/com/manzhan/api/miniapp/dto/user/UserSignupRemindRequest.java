package com.manzhan.api.miniapp.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 报名进度提醒设置请求（API-C-105）。
 *
 * @param enabled 是否开启提醒
 */
public record UserSignupRemindRequest(
        @Schema(description = "是否开启报名进度提醒", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "true")
        boolean enabled) {
}
