package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** API-SYS-14 新增菜单/权限点请求体。 */
@Schema(description = "新增菜单/权限点请求")
public record MenuCreateRequest(

        @Schema(description = "父级 ID（0 = 根）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请选择父级菜单")
        Long parentId,

        @Schema(description = "菜单名称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入菜单名称")
        String menuName,

        @Schema(description = "类型：DIR / MENU / BUTTON", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择类型")
        String menuType,

        @Schema(description = "路由路径（MENU 必填）")
        String routePath,

        @Schema(description = "组件路径")
        String component,

        @Schema(description = "权限标识（BUTTON 必填，格式 adm:{模块}:{动作}）")
        String permCode,

        @Schema(description = "图标")
        String icon,

        @Schema(description = "排序，默认 0")
        Integer sort,

        @Schema(description = "是否可见，默认 true")
        Boolean visible,

        @Schema(description = "状态：ENABLED / DISABLED，默认 ENABLED")
        String status) {
}
