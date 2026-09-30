package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.system.MenuCreateRequest;
import com.manzhan.api.admin.dto.system.MenuTreeNode;
import com.manzhan.api.admin.dto.system.MenuUpdateRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.AdminMenu;
import com.manzhan.domain.admin.service.AdminRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统管理 · 菜单/权限点（契约 §5.2 SYS-13 ~ SYS-16，ADM-A04）。
 *
 * <p>SYS-13 的过滤语义：keyword/menuType/status 过滤后，保留命中节点及其祖先链，
 * 保证树形结构完整（不会出现「子节点无父」的断链）。
 */
@RestController
@RequestMapping("/api/admin/system/menus")
@Tag(name = "系统管理 · 菜单/权限点", description = "菜单权限树、新增、编辑（含拖拽排序）、删除")
public class SystemMenuController {

    private final AdminRoleService adminRoleService;

    public SystemMenuController(AdminRoleService adminRoleService) {
        this.adminRoleService = adminRoleService;
    }

    /** API-SYS-13 菜单/权限树。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:system:menu:list')")
    @Operation(summary = "菜单/权限树", description = "keyword 匹配名称/权限标识；过滤后保留命中节点及祖先链")
    public R<List<MenuTreeNode>> tree(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String menuType,
            @RequestParam(required = false) String status) {
        List<AdminMenu> flat = adminRoleService.listMenus(keyword, menuType, status);
        return R.ok(buildTree(flat));
    }

    /** API-SYS-14 新增菜单/权限点。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:system:menu:create')")
    @OperationLog(module = "系统管理", action = "新增菜单/权限点", targetType = "admin_menu")
    @Operation(summary = "新增菜单/权限点", description = "permCode 全局唯一；MENU 必填 routePath，BUTTON 必填 permCode；父级必须是 DIR")
    public R<Map<String, Long>> create(@Valid @RequestBody MenuCreateRequest request) {
        Long id = adminRoleService.createMenu(SecurityUtils.currentPrincipal().adminId(),
                request.parentId(), request.menuName(), request.menuType(),
                request.routePath(), request.component(), request.permCode(), request.icon(),
                request.sort(), request.visible(), request.status());
        return R.ok(Map.of("id", id));
    }

    /** API-SYS-15 编辑菜单/权限点（支持只传 parentId+sort 的拖拽排序）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:menu:update')")
    @OperationLog(module = "系统管理", action = "编辑菜单/权限点", targetType = "admin_menu")
    @Operation(summary = "编辑菜单/权限点", description = "完整编辑或拖拽排序（仅 parentId+sort）；version 乐观锁")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody MenuUpdateRequest request) {
        adminRoleService.updateMenu(SecurityUtils.currentPrincipal().adminId(), id,
                request.parentId(), request.menuName(), request.menuType(),
                request.routePath(), request.component(), request.permCode(), request.icon(),
                request.sort(), request.visible(), request.status(), request.version());
        return R.ok();
    }

    /** API-SYS-16 删除菜单/权限点。 */
    @DeleteMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:menu:delete')")
    @OperationLog(module = "系统管理", action = "删除菜单/权限点", targetType = "admin_menu")
    @Operation(summary = "删除菜单/权限点", description = "存在子节点或被角色引用时拒绝")
    public R<Void> delete(@PathVariable Long id) {
        adminRoleService.deleteMenu(id);
        return R.ok();
    }

    // ==================== 组树 ====================

    /**
     * 扁平 → 树。节点按 (parent_id, sort, id) 有序返回；
     * 找不到父节点的孤儿（父被过滤掉）挂到根，避免管理树出现「看不见的节点」。
     */
    private List<MenuTreeNode> buildTree(List<AdminMenu> flat) {
        Map<Long, MenuTreeNode> nodes = new LinkedHashMap<>();
        for (AdminMenu menu : flat) {
            nodes.put(menu.getId(), MenuTreeNode.of(menu));
        }
        List<MenuTreeNode> roots = new ArrayList<>();
        for (MenuTreeNode node : nodes.values()) {
            MenuTreeNode parent = node.parentId() == null ? null : nodes.get(node.parentId());
            if (parent == null || node.parentId() == AdminMenu.ROOT_PARENT_ID) {
                roots.add(node);
            } else {
                parent.children().add(node);
            }
        }
        return roots;
    }
}
