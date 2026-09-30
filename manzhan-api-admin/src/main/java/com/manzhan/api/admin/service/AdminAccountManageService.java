package com.manzhan.api.admin.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.api.admin.dto.system.AdminAccountItem;
import com.manzhan.api.admin.dto.system.RoleItem;
import com.manzhan.api.admin.security.AdminTokenStore;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.core.PageResult;
import com.manzhan.domain.admin.entity.AdminRole;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.service.AdminAccountService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 管理员账号管理应用服务（SYS-01 ~ SYS-07）。
 *
 * <p>与领域层 {@link AdminAccountService} 的分工：领域层只管三张表的持久化与守卫；
 * 本类负责 DTO 组装、以及「停用 / 重置密码后使在线令牌立即失效」的会话层动作
 * （删除 Redis {@code admin:token:{id}}，与契约 SYS-04/05 的前置条件对应）。
 */
@Service
public class AdminAccountManageService {

    private final AdminAccountService adminAccountService;
    private final AdminTokenStore adminTokenStore;

    public AdminAccountManageService(AdminAccountService adminAccountService,
                                     AdminTokenStore adminTokenStore) {
        this.adminAccountService = adminAccountService;
        this.adminTokenStore = adminTokenStore;
    }

    // ==================== 管理员账号（SYS-01 ~ SYS-06） ====================

    public PageResult<AdminAccountItem> pageAccounts(String keyword, String status, Long roleId,
                                                     PageQuery query) {
        Page<AdminUser> page = adminAccountService.pageUsers(keyword, status, roleId, query);
        Map<Long, List<AdminRole>> rolesByUser =
                adminAccountService.rolesByUserIds(page.getRecords().stream().map(AdminUser::getId).toList());
        List<AdminAccountItem> items = page.getRecords().stream()
                .map(user -> toItem(user, rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
        return PageResult.of(items, page.getTotal(), page.getCurrent(), page.getSize());
    }

    public Long create(Long operatorId,
                       String username, String password, String nickname, String realName,
                       String phone, String email, String remark, List<Long> roleIds) {
        return adminAccountService.create(operatorId, username, password, nickname,
                realName, phone, email, remark, roleIds);
    }

    public void update(Long operatorId, Long id, String nickname, String realName,
                       String phone, String email, String remark, Long version) {
        adminAccountService.updateProfile(operatorId, id, nickname, realName, phone, email, remark, version);
    }

    public void changeStatus(Long operatorId, Long id, String status, String reason) {
        AdminUser user = adminAccountService.changeStatus(operatorId, id, status, reason);
        if (AdminUser.STATUS_DISABLED.equals(status)) {
            // 契约 SYS-04：停用后立即失效在线令牌
            invalidateSession(user.getId());
        }
    }

    public void resetPassword(Long operatorId, Long id, String newPassword, boolean needChangePwd) {
        AdminUser user = adminAccountService.resetPassword(operatorId, id, newPassword, needChangePwd);
        // 契约 SYS-05：重置后该账号在线令牌失效
        invalidateSession(user.getId());
    }

    public void assignRoles(Long operatorId, Long id, List<Long> roleIds) {
        adminAccountService.assignRoles(operatorId, id, roleIds);
    }

    // ==================== 角色列表（SYS-07） ====================

    public PageResult<RoleItem> pageRoles(String keyword, String status, PageQuery query) {
        Page<AdminRole> page = adminAccountService.pageRoles(keyword, status, query);
        Map<Long, Long> userCount = adminAccountService.countUsersByRoleIds(
                page.getRecords().stream().map(AdminRole::getId).toList());
        List<RoleItem> items = page.getRecords().stream()
                .map(role -> new RoleItem(
                        role.getId(), role.getRoleCode(), role.getRoleName(), role.getDescription(),
                        role.getDataScope(), role.getStatus(), role.getIsSystem(),
                        role.getSort(), role.getVersion(),
                        userCount.getOrDefault(role.getId(), 0L), role.getCreatedAt()))
                .toList();
        return PageResult.of(items, page.getTotal(), page.getCurrent(), page.getSize());
    }

    // ==================== 内部工具 ====================

    private AdminAccountItem toItem(AdminUser user, List<AdminRole> roles) {
        return new AdminAccountItem(
                user.getId(), user.getUsername(), user.getNickname(), user.getRealName(),
                user.getPhone(), user.getEmail(), user.getStatus(), user.getIsSuper(),
                roles.stream()
                        .map(role -> new AdminAccountItem.RoleOption(
                                role.getId(), role.getRoleCode(), role.getRoleName()))
                        .toList(),
                user.getLastLoginTime(), user.getLastLoginIp(), user.getNeedChangePwd(),
                user.getRemark(), user.getVersion(), user.getCreatedAt());
    }

    private void invalidateSession(Long adminId) {
        // 停用 / 重置密码：吊销该账号全部会话（含各端 refresh token）
        adminTokenStore.revokeAll(adminId);
    }
}
