package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** API-SYS-08 新增角色请求体。 */
@Schema(description = "新增角色请求")
public record RoleCreateRequest(

        @Schema(description = "角色编码（唯一，大写字母开头，字母/数字/下划线）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入角色编码")
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$", message = "角色编码须为大写字母开头的字母/数字/下划线组合")
        String roleCode,

        @Schema(description = "角色名称（唯一）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入角色名称")
        String roleName,

        @Schema(description = "描述")
        String description,

        @Schema(description = "排序，默认 0")
        Integer sort,

        @Schema(description = "状态：ENABLED / DISABLED，默认 ENABLED")
        String status) {
}
