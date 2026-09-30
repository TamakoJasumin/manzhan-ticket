package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** API-SYS-09 编辑角色请求体（roleCode 不可修改，系统内置角色同样只改名称/描述等）。 */
@Schema(description = "编辑角色请求")
public record RoleUpdateRequest(

        @Schema(description = "角色名称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入角色名称")
        String roleName,

        @Schema(description = "描述")
        String description,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "状态：ENABLED / DISABLED")
        String status,

        @Schema(description = "乐观锁版本号", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "缺少版本号，请刷新后重试")
        Long version) {
}
