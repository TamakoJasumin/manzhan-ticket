package com.manzhan.domain.admin.model;

import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 前端导航菜单节点（契约 API-AUTH-04 的 {@code menus} 元素）。
 *
 * <p>字段名与契约一致；{@code children} <b>恒非 null</b>（叶子节点为空数组），
 * 因为契约的响应示例里是 {@code "children": []}，前端递归渲染时不该做 null 判断。
 */
@Getter
@Setter
public class MenuNode implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long parentId;

    private String menuName;

    /** DIR 目录 / MENU 菜单（BUTTON 不进导航） */
    private String menuType;

    private String routePath;

    private String component;

    private String icon;

    private Integer sort;

    private List<MenuNode> children = new ArrayList<>();
}
