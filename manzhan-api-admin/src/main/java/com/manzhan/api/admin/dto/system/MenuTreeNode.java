package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/** API-SYS-13 菜单/权限树节点（含 BUTTON 权限点，字段比导航菜单树 MenuNode 全）。 */
@Schema(description = "菜单/权限树节点")
public record MenuTreeNode(

        @Schema(description = "菜单 ID（雪花 ID 字符串）")
        Long id,

        @Schema(description = "父级 ID，0 = 根")
        Long parentId,

        @Schema(description = "菜单名称")
        String menuName,

        @Schema(description = "类型：DIR / MENU / BUTTON")
        String menuType,

        @Schema(description = "路由路径（MENU）")
        String routePath,

        @Schema(description = "组件路径")
        String component,

        @Schema(description = "权限标识（BUTTON）")
        String permCode,

        @Schema(description = "图标")
        String icon,

        @Schema(description = "排序")
        Integer sort,

        @Schema(description = "是否可见")
        Boolean visible,

        @Schema(description = "状态：ENABLED / DISABLED")
        String status,

        @Schema(description = "子节点")
        List<MenuTreeNode> children) {

    public static MenuTreeNode of(com.manzhan.domain.admin.entity.AdminMenu m) {
        return new MenuTreeNode(m.getId(), m.getParentId(), m.getMenuName(), m.getMenuType(),
                m.getRoutePath(), m.getComponent(), m.getPermCode(), m.getIcon(),
                m.getSort(), m.getVisible(), m.getStatus(), new ArrayList<>());
    }
}
