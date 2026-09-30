package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 菜单 / 权限点（表 {@code admin_menu}）。
 *
 * <p>三种类型（见契约 §7.2）：
 * <ul>
 *   <li>{@code DIR} —— 模块目录，构成导航树第一层</li>
 *   <li>{@code MENU} —— 页面，构成导航树第二层</li>
 *   <li>{@code BUTTON} —— 按钮级权限点，**不进导航**，仅用于 {@code @PreAuthorize} 与前端按钮显隐</li>
 * </ul>
 *
 * <p>{@code perm_code} 命名规则 {@code adm:{模块}:{动作}}，全局唯一。
 */
@Getter
@Setter
@TableName("admin_menu")
public class AdminMenu extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 父级菜单 ID，0 = 根 */
    private Long parentId;

    /** 菜单名称 */
    private String menuName;

    /** 类型：DIR 目录 / MENU 菜单 / BUTTON 按钮权限点 */
    private String menuType;

    /** 前端路由路径（MENU 必填） */
    private String routePath;

    /** 前端组件路径 */
    private String component;

    /** 权限标识 adm:{模块}:{动作}，全局唯一 */
    private String permCode;

    /** 图标 */
    private String icon;

    /** 排序 */
    private Integer sort;

    /** 是否在菜单中可见 */
    private Boolean visible;

    /** 状态：ENABLED / DISABLED */
    private String status;

    // ==================== 枚举常量 ====================

    public static final String TYPE_DIR = "DIR";
    public static final String TYPE_MENU = "MENU";
    public static final String TYPE_BUTTON = "BUTTON";

    public static final String STATUS_ENABLED = "ENABLED";

    /** 根节点哨兵值 */
    public static final long ROOT_PARENT_ID = 0L;
}
