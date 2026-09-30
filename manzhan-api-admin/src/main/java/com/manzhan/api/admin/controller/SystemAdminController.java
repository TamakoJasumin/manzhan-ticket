package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.aspect.OperationLog;
import com.manzhan.api.admin.dto.system.AdminAccountItem;
import com.manzhan.api.admin.dto.system.AdminCreateRequest;
import com.manzhan.api.admin.dto.system.AdminResetPwdRequest;
import com.manzhan.api.admin.dto.system.AdminRolesRequest;
import com.manzhan.api.admin.dto.system.AdminStatusRequest;
import com.manzhan.api.admin.dto.system.AdminUpdateRequest;
import com.manzhan.api.admin.security.SecurityUtils;
import com.manzhan.api.admin.service.AdminAccountManageService;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.common.core.R;
import com.manzhan.domain.admin.entity.AdminRole;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.service.AdminAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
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
 * 系统管理 · 管理员账号（契约 §5.2 SYS-01 ~ SYS-06，ADM-A02）。
 *
 * <p>写接口全部带 {@code @OperationLog}（管理端每个写接口必留痕）；
 * 权限标识见契约 §4.2。停用 / 重置密码后在线令牌由应用服务立即失效。
 * 额外提供 GET /{id} 详情供编辑弹窗回显（复用 list 权限，契约未单列）。
 */
@RestController
@RequestMapping("/api/admin/system/admins")
@Tag(name = "系统管理 · 管理员账号", description = "账号列表、新增、编辑、启停用、重置密码、分配角色")
public class SystemAdminController {

    private final AdminAccountManageService manageService;
    private final AdminAccountService adminAccountService;

    public SystemAdminController(AdminAccountManageService manageService,
                                 AdminAccountService adminAccountService) {
        this.manageService = manageService;
        this.adminAccountService = adminAccountService;
    }

    /** API-SYS-01 管理员账号列表（分页）。 */
    @GetMapping
    @PreAuthorize("@admAuth.has('adm:system:admin:list')")
    @Operation(summary = "管理员账号列表", description = "keyword 模糊账号/昵称；status 精确；roleId 按角色过滤")
    public R<PageResult<AdminAccountItem>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long roleId,
            PageQuery query) {
        return R.ok(manageService.pageAccounts(keyword, status, roleId, query));
    }

    /** API-SYS-02 新增管理员。 */
    @PostMapping
    @PreAuthorize("@admAuth.has('adm:system:admin:create')")
    @OperationLog(module = "系统管理", action = "新增管理员", targetType = "admin_user")
    @Operation(summary = "新增管理员", description = "username 全局唯一；初始密码强制首次登录改密")
    public R<Map<String, Long>> create(@Valid @RequestBody AdminCreateRequest request) {
        Long id = manageService.create(SecurityUtils.currentPrincipal().adminId(),
                request.username(), request.password(), request.nickname(),
                request.realName(), request.phone(), request.email(), request.remark(),
                request.roleIds());
        return R.ok(Map.of("id", id));
    }

    /** API-SYS-03 编辑管理员（乐观锁）。 */
    @PutMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:admin:update')")
    @OperationLog(module = "系统管理", action = "编辑管理员", targetType = "admin_user")
    @Operation(summary = "编辑管理员", description = "username 不可修改；version 乐观锁，冲突返回 50001")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody AdminUpdateRequest request) {
        manageService.update(SecurityUtils.currentPrincipal().adminId(), id,
                request.nickname(), request.realName(), request.phone(),
                request.email(), request.remark(), request.version());
        return R.ok();
    }

    /** API-SYS-04 启用/停用。停用后在线令牌立即失效。 */
    @PutMapping("/{id}/status")
    @PreAuthorize("@admAuth.has('adm:system:admin:status')")
    @OperationLog(module = "系统管理", action = "启用/停用管理员", targetType = "admin_user")
    @Operation(summary = "启用/停用管理员", description = "不允许停用超管与本人；停用立即踢下线")
    public R<Void> changeStatus(@PathVariable Long id, @Valid @RequestBody AdminStatusRequest request) {
        manageService.changeStatus(SecurityUtils.currentPrincipal().adminId(), id,
                request.status(), request.reason());
        return R.ok();
    }

    /** API-SYS-05 重置密码。重置后该账号在线令牌失效。 */
    @PutMapping("/{id}/password")
    @PreAuthorize("@admAuth.has('adm:system:admin:password')")
    @OperationLog(module = "系统管理", action = "重置管理员密码", targetType = "admin_user",
            recordParams = false)
    @Operation(summary = "重置管理员密码", description = "超管与本人不可重置；重置后强制下次登录改密（可配置）并踢下线")
    public R<Void> resetPassword(@PathVariable Long id,
                                 @Valid @RequestBody AdminResetPwdRequest request) {
        manageService.resetPassword(SecurityUtils.currentPrincipal().adminId(), id,
                request.newPassword(), request.needChangePwdOrDefault());
        return R.ok();
    }

    /** API-SYS-06 分配角色（全量覆盖）。 */
    @PutMapping("/{id}/roles")
    @PreAuthorize("@admAuth.has('adm:system:admin:role')")
    @OperationLog(module = "系统管理", action = "分配管理员角色", targetType = "admin_user")
    @Operation(summary = "分配管理员角色", description = "全量覆盖 admin_user_role；超管不可改")
    public R<Void> assignRoles(@PathVariable Long id, @Valid @RequestBody AdminRolesRequest request) {
        manageService.assignRoles(SecurityUtils.currentPrincipal().adminId(), id, request.roleIds());
        return R.ok();
    }

    /** 编辑回显：单管理员详情（契约未单列，复用 list 权限）。 */
    @GetMapping("/{id}")
    @PreAuthorize("@admAuth.has('adm:system:admin:list')")
    @Operation(summary = "管理员详情", description = "编辑弹窗回显用（roles/version/remark）")
    public R<AdminAccountItem> detail(@PathVariable Long id) {
        AdminUser user = adminAccountService.requireUser(id);
        List<AdminRole> roles = adminAccountService.rolesByUserIds(List.of(id))
                .getOrDefault(id, List.of());
        AdminAccountItem item = new AdminAccountItem(
                user.getId(), user.getUsername(), user.getNickname(), user.getRealName(),
                user.getPhone(), user.getEmail(), user.getStatus(), user.getIsSuper(),
                roles.stream()
                        .map(role -> new AdminAccountItem.RoleOption(
                                role.getId(), role.getRoleCode(), role.getRoleName()))
                        .toList(),
                user.getLastLoginTime(), user.getLastLoginIp(), user.getNeedChangePwd(),
                user.getRemark(), user.getVersion(), user.getCreatedAt());
        return R.ok(item);
    }
}
