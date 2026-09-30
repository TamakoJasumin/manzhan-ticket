package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** API-SYS-12 绑定/解绑角色菜单权限请求体（全量覆盖 admin_role_menu）。 */
@Schema(description = "绑定角色菜单权限请求")
public record RoleMenusRequest(

        @Schema(description = "菜单/权限点 ID 全量列表", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "缺少菜单 ID 列表")
        List<Long> menuIds) {
}
