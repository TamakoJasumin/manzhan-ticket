package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;

import java.util.List;

/** API-SYS-02 新增管理员请求体。 */
@Schema(description = "新增管理员请求")
public record AdminCreateRequest(

        @Schema(description = "登录账号，全局唯一", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入登录账号")
        String username,

        @Schema(description = "初始密码（≥8 位，含字母与数字）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入初始密码")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$",
                message = "初始密码至少 8 位，且需同时包含字母与数字")
        String password,

        @Schema(description = "昵称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入昵称")
        String nickname,

        @Schema(description = "真实姓名")
        String realName,

        @Schema(description = "手机号")
        String phone,

        @Schema(description = "邮箱")
        String email,

        @Schema(description = "备注")
        String remark,

        @Schema(description = "角色 ID 列表", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "请至少选择一个角色")
        List<Long> roleIds) {
}
