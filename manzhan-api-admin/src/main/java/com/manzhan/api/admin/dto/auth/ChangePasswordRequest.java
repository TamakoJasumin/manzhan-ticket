package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** API-AUTH-05 修改本人密码请求体。 */
@Schema(description = "修改本人密码请求")
public record ChangePasswordRequest(

        @Schema(description = "旧密码明文", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入原密码")
        String oldPassword,

        @Schema(description = "新密码明文（≥8 位，含字母与数字）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入新密码")
        String newPassword) {
}
