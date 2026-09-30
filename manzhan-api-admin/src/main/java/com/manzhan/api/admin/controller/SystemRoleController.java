package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.system.RoleCreateRequest;
import com.manzhan.api.admin.dto.system.RoleItem;
import com.manzhan.api.admin.dto.system.RoleMenusRequest;
import com.manzhan.api.admin.dto.system.RoleUpdateRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.service.AdminAccountManageService;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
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

import java.util.List;
import java.util.Map;

/**
 * 系统管理 · 角色（契约 §5.2 SYS-07 ~ SYS-12，ADM-A03）。
 */
@RestController
@RequestMapping("/api/admin/system/roles")
@Tag(name = "系统管理 · 角色", description = "角色列表/CRUD、菜单权限绑定")
public class SystemRoleController {

    private final AdminAccountManageService manageService;
    private final AdminRoleService adminRoleService;

    public SystemRoleController(AdminAccountManageService manageService,
                                AdminRoleService adminRoleService) {
        this.manageService = manageService;
        this.adminRoleService = adminRoleService;
    }

    /** API-SYS-07 角色列表（分页，含 userCount）。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:system:role:list')")
    @Operation(summary = "角色列表", description = "keyword 匹配编码/名称；含关联账号数 userCount")
    public R<PageResult<RoleItem>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            PageQuery query) {
        return R.ok(manageService.pageRoles(keyword, status, query));
    }

    /** API-SYS-08 新增角色。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:system:role:create')")
    @OperationLog(module = "系统管理", action = "新增角色", targetType = "admin_role")
    @Operation(summary = "新增角色", description = "roleCode 唯一（大写字母+下划线）；roleName 唯一")
    public R<Map<String, Long>> create(@Valid @RequestBody RoleCreateRequest request) {
        Long id = adminRoleService.createRole(SecurityUtils.currentPrincipal().adminId(),
                request.roleCode(), request.roleName(), request.description(),
                request.sort(), request.status());
        return R.ok(Map.of("id", id));
    }

    /** API-SYS-09 编辑角色（乐观锁）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:role:update')")
    @OperationLog(module = "系统管理", action = "编辑角色", targetType = "admin_role")
    @Operation(summary = "编辑角色", description = "roleCode 不可修改；version 乐观锁")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody RoleUpdateRequest request) {
        adminRoleService.updateRole(SecurityUtils.currentPrincipal().adminId(), id,
                request.roleName(), request.description(), request.sort(),
                request.status(), request.version());
        return R.ok();
    }

    /** API-SYS-10 删除角色。 */
    @DeleteMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:role:delete')")
    @OperationLog(module = "系统管理", action = "删除角色", targetType = "admin_role")
    @Operation(summary = "删除角色", description = "系统内置 / 已被账号引用的角色不可删除")
    public R<Void> delete(@PathVariable Long id) {
        adminRoleService.deleteRole(id);
        return R.ok();
    }

    /** API-SYS-11 角色已绑定的菜单/权限点 ID 集合。 */
    @GetMapping("/{id}/menus")
    @PreAuthorize("@admAuth.has('adm:system:role:list')")
    @Operation(summary = "角色已绑定权限点", description = "返回 menuIds 与 isSystem（内置角色禁编辑）")
    public R<Map<String, Object>> roleMenus(@PathVariable Long id) {
        List<Long> menuIds = adminRoleService.menuIdsOfRole(id);
        boolean isSystem = adminRoleService.isSystemRole(id);
        return R.ok(Map.of("menuIds", menuIds, "isSystem", isSystem));
    }

    /** API-SYS-12 绑定/解绑角色菜单权限（全量覆盖）。 */
    @PutMapping("/{id}/menus")
    @PreAuthorize("@admAuth.has('adm:system:role:menu')")
    @OperationLog(module = "系统管理", action = "绑定角色菜单权限", targetType = "admin_role")
    @Operation(summary = "绑定角色菜单权限", description = "全量覆盖 admin_role_menu；系统内置角色不可改")
    public R<Void> assignMenus(@PathVariable Long id, @Valid @RequestBody RoleMenusRequest request) {
        adminRoleService.assignMenus(SecurityUtils.currentPrincipal().adminId(), id, request.menuIds());
        return R.ok();
    }
}
