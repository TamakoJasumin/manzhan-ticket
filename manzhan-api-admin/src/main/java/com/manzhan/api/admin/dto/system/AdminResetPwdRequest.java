package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** API-SYS-05 重置管理员密码请求体。 */
@Schema(description = "重置管理员密码请求")
public record AdminResetPwdRequest(

        @Schema(description = "新密码明文（≥8 位，含字母与数字）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入新密码")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$",
                message = "新密码至少 8 位，且需同时包含字母与数字")
        String newPassword,

        @Schema(description = "是否强制下次登录改密，默认 true")
        Boolean needChangePwd) {

    /** needChangePwd 缺省按 true 处理（契约：默认 true）。 */
    public boolean needChangePwdOrDefault() {
        return needChangePwd == null || needChangePwd;
    }
}
