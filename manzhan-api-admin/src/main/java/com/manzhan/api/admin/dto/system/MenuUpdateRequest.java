package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/**
 * API-SYS-15 编辑菜单/权限点请求体。
 *
 * <p>支持两种语义：
 * <ul>
 *   <li>完整编辑：menuName / menuType 等字段齐全</li>
 *   <li>拖拽排序：只传 parentId + sort（其余字段不更新）</li>
 * </ul>
 */
@Schema(description = "编辑菜单/权限点请求")
public record MenuUpdateRequest(

        @Schema(description = "父级 ID（0 = 根；拖拽排序时必传）")
        Long parentId,

        @Schema(description = "菜单名称（完整编辑时必填）")
        String menuName,

        @Schema(description = "类型：DIR / MENU / BUTTON")
        String menuType,

        @Schema(description = "路由路径（MENU 必填）")
        String routePath,

        @Schema(description = "组件路径")
        String component,

        @Schema(description = "权限标识（BUTTON 必填）")
        String permCode,

        @Schema(description = "图标")
        String icon,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "是否可见")
        Boolean visible,

        @Schema(description = "状态：ENABLED / DISABLED")
        String status,

        @Schema(description = "乐观锁版本号（完整编辑时必传）")
        Long version) {
}
