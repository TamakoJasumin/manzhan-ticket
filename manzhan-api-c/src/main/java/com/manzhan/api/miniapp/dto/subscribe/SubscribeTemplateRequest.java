package com.manzhan.api.miniapp.dto.subscribe;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 订阅消息模板请求（API-C-119）。
 *
 * @param scene 订阅场景（如 {@code SIGNUP_RESULT} 报名审核结果）
 */
public record SubscribeTemplateRequest(
        @NotBlank(message = "订阅场景不能为空")
        @Size(max = 64, message = "订阅场景长度不合法")
        @Schema(description = "订阅场景", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "SIGNUP_RESULT")
        String scene) {
}
