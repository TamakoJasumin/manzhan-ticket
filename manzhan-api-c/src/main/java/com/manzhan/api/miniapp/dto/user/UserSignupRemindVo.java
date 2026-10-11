package com.manzhan.api.miniapp.dto.user;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 报名进度提醒设置结果（API-C-105）。
 *
 * @param enabled 设置后的状态（回显，便于前端确认写入生效）
 */
public record UserSignupRemindVo(
        @Schema(description = "设置后的提醒状态") boolean enabled) {
}
