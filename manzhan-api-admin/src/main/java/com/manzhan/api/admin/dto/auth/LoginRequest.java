package com.manzhan.api.admin.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** API-AUTH-02 登录请求体。 */
@Schema(description = "管理员登录请求")
public record LoginRequest(

        @Schema(description = "登录账号", example = "admin", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入账号")
        String username,

        @Schema(description = "明文密码（HTTPS 传输；服务端 BCrypt 校验）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入密码")
        String password,

        @Schema(description = "验证码 UUID（API-AUTH-01 返回）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入验证码")
        String captchaUuid,

        @Schema(description = "用户输入的验证码（一次性）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入验证码")
        String captchaCode) {
}
