package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** API-SYS-06 分配管理员角色请求体（全量覆盖，传空数组 = 清空角色）。 */
@Schema(description = "分配管理员角色请求")
public record AdminRolesRequest(

        @Schema(description = "角色 ID 列表（全量覆盖）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "缺少角色列表")
        List<Long> roleIds) {
}
