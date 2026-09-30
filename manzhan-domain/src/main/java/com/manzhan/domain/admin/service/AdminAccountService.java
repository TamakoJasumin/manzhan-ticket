package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.AdminRole;
import com.manzhan.domain.admin.entity.AdminUser;
import com.manzhan.domain.admin.entity.AdminUserRole;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.domain.admin.mapper.AdminRoleMapper;
import com.manzhan.domain.admin.mapper.AdminUserMapper;
import com.manzhan.domain.admin.mapper.AdminUserRoleMapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理员账号领域服务（SYS-01 ~ SYS-07，ADM-A02/A03）。
 *
 * <p>职责边界：只做 {@code admin_user} / {@code admin_role} / {@code admin_user_role}
 * 三张表的持久化与业务守卫；<b>在线令牌失效属于会话层职责</b>，由 api-admin 的
 * 应用服务在调用本类成功后操作 {@code AdminTokenStore}，本类不感知 Redis。
 *
 * <p>密码哈希沿用 {@link AdminAuthService} 的模式：领域内静态 BCrypt（spring-security-crypto
 * 仅是加密工具库，不违反 domain 禁 Web/Security 依赖的纪律，enforcer 白名单已含）。
 */
@Service
public class AdminAccountService {

    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder(10);

    private final AdminUserMapper adminUserMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final AdminUserRoleMapper adminUserRoleMapper;

    public AdminAccountService(AdminUserMapper adminUserMapper,
                               AdminRoleMapper adminRoleMapper,
                               AdminUserRoleMapper adminUserRoleMapper) {
        this.adminUserMapper = adminUserMapper;
        this.adminRoleMapper = adminRoleMapper;
        this.adminUserRoleMapper = adminUserRoleMapper;
    }

    // ==================== 查询（SYS-01 / SYS-07） ====================

    /** SYS-01：管理员账号分页。keyword 模糊匹配账号/昵称；roleId 经关联表过滤。 */
    public Page<AdminUser> pageUsers(String keyword, String status, Long roleId, PageQuery query) {
        LambdaQueryWrapper<AdminUser> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(AdminUser::getUsername, keyword)
                    .or().like(AdminUser::getNickname, keyword));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(AdminUser::getStatus, status);
        }
        if (roleId != null) {
            List<Long> userIds = userIdsOfRole(roleId);
            if (userIds.isEmpty()) {
                // 空结果直接返回空页，避免 IN () 生成非法 SQL
                return Page.of(query.normalizedPageNum(), query.normalizedPageSize());
            }
            wrapper.in(AdminUser::getId, userIds);
        }
        wrapper.orderByDesc(AdminUser::getCreatedAt).orderByDesc(AdminUser::getId);
        return adminUserMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** SYS-07：角色分页（keyword 匹配编码/名称）。 */
    public Page<AdminRole> pageRoles(String keyword, String status, PageQuery query) {
        LambdaQueryWrapper<AdminRole> wrapper = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(AdminRole::getRoleCode, keyword)
                    .or().like(AdminRole::getRoleName, keyword));
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(AdminRole::getStatus, status);
        }
        wrapper.orderByAsc(AdminRole::getSort).orderByDesc(AdminRole::getId);
        return adminRoleMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
    }

    /** 批量统计角色关联账号数（SYS-07 的 userCount），key = roleId。 */
    public Map<Long, Long> countUsersByRoleIds(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<AdminUserRole> links = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRole>().in(AdminUserRole::getRoleId, roleIds));
        return links.stream().collect(Collectors.groupingBy(AdminUserRole::getRoleId, Collectors.counting()));
    }

    /** 批量查用户的角色集合，key = adminUserId（SYS-01 列表 roles 字段）。 */
    public Map<Long, List<AdminRole>> rolesByUserIds(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<AdminUserRole> links = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRole>().in(AdminUserRole::getAdminUserId, userIds));
        if (links.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, AdminRole> roleById = adminRoleMapper.selectBatchIds(
                        links.stream().map(AdminUserRole::getRoleId).distinct().toList())
                .stream().collect(Collectors.toMap(AdminRole::getId, Function.identity()));
        return links.stream()
                .filter(link -> roleById.containsKey(link.getRoleId()))
                .collect(Collectors.groupingBy(AdminUserRole::getAdminUserId,
                        Collectors.mapping(link -> roleById.get(link.getRoleId()), Collectors.toList())));
    }

    /** 某管理员的当前角色 ID 集合（编辑回显用）。 */
    public List<Long> roleIdsOf(Long adminUserId) {
        return adminUserRoleMapper.selectList(
                        new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getAdminUserId, adminUserId))
                .stream().map(AdminUserRole::getRoleId).toList();
    }

    // ==================== 写操作（SYS-02 ~ SYS-06） ====================

    /** SYS-02：新增管理员。返回新 ID。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public Long create(Long operatorId, String username, String rawPassword, String nickname,
                       String realName, String phone, String email, String remark,
                       List<Long> roleIds) {
        Long exists = adminUserMapper.selectCount(
                new LambdaQueryWrapper<AdminUser>().eq(AdminUser::getUsername, username));
        if (exists != null && exists > 0) {
            throw new BizException(AdminErrorCode.USERNAME_EXISTS);
        }
        assertRolesUsable(roleIds);

        AdminUser user = new AdminUser();
        user.setUsername(username);
        user.setPassword(PASSWORD_ENCODER.encode(rawPassword));
        user.setNickname(nickname);
        user.setRealName(realName);
        user.setPhone(phone);
        user.setEmail(email);
        user.setRemark(remark);
        user.setStatus(AdminUser.STATUS_ENABLED);
        user.setIsSuper(false);
        // 初始密码由管理员代设：强制首次登录改密
        user.setNeedChangePwd(true);
        user.setCreatedBy(operatorId);
        user.setUpdatedBy(operatorId);
        adminUserMapper.insert(user);
        replaceUserRoles(operatorId, user.getId(), roleIds);
        return user.getId();
    }

    /** SYS-03：编辑资料（username 不可改；乐观锁 version 必传）。 */
    @Transactional
    public void updateProfile(Long operatorId, Long id, String nickname, String realName,
                              String phone, String email, String remark, Long version) {
        AdminUser user = requireUser(id);
        user.setNickname(nickname);
        user.setRealName(realName);
        user.setPhone(phone);
        user.setEmail(email);
        user.setRemark(remark);
        user.setVersion(version);
        user.setUpdatedBy(operatorId);
        if (adminUserMapper.updateById(user) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    /** SYS-04：启用/停用。停用超管或本人拒绝；返回被操作账号（应用层据此失效令牌）。 */
    @Transactional
    public AdminUser changeStatus(Long operatorId, Long id, String status, String reason) {
        AdminUser user = requireUser(id);
        if (user.isSuperAdmin() || Objects.equals(operatorId, id)) {
            throw new BizException(AdminErrorCode.SUPER_ADMIN_PROTECTED);
        }
        if (AdminUser.STATUS_DISABLED.equals(status)) {
            user.setRemark(appendReason(user.getRemark(), reason));
        }
        user.setStatus(status);
        user.setUpdatedBy(operatorId);
        adminUserMapper.updateById(user);
        return user;
    }

    /** SYS-05：重置密码。超管与本人拒绝；返回被操作账号（应用层据此失效令牌）。 */
    @Transactional
    public AdminUser resetPassword(Long operatorId, Long id, String rawPassword, boolean needChangePwd) {
        AdminUser user = requireUser(id);
        if (user.isSuperAdmin() || Objects.equals(operatorId, id)) {
            throw new BizException(AdminErrorCode.SUPER_ADMIN_PROTECTED);
        }
        user.setPassword(PASSWORD_ENCODER.encode(rawPassword));
        user.setNeedChangePwd(needChangePwd);
        user.setPwdUpdateTime(java.time.LocalDateTime.now());
        user.setUpdatedBy(operatorId);
        adminUserMapper.updateById(user);
        return user;
    }

    /** SYS-06：分配角色（全量覆盖）。超管不可改；角色必须存在且启用。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public void assignRoles(Long operatorId, Long id, List<Long> roleIds) {
        AdminUser user = requireUser(id);
        if (user.isSuperAdmin()) {
            throw new BizException(AdminErrorCode.SUPER_ADMIN_PROTECTED);
        }
        assertRolesUsable(roleIds);
        replaceUserRoles(operatorId, id, roleIds);
    }

    // ==================== 内部工具 ====================

    public AdminUser requireUser(Long id) {
        AdminUser user = adminUserMapper.selectById(id);
        if (user == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return user;
    }

    /** 角色 ID 必须都存在且 ENABLED（SYS-02/06 前置条件）。 */
    private void assertRolesUsable(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return; // SYS-06 允许空数组 = 清空角色
        }
        List<Long> distinct = roleIds.stream().distinct().toList();
        List<AdminRole> roles = adminRoleMapper.selectBatchIds(distinct);
        boolean allUsable = roles.size() == distinct.size()
                && roles.stream().allMatch(r -> AdminUser.STATUS_ENABLED.equals(r.getStatus()));
        if (!allUsable) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
    }

    private void replaceUserRoles(Long operatorId, Long userId, List<Long> roleIds) {
        adminUserRoleMapper.delete(
                new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getAdminUserId, userId));
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        for (Long roleId : roleIds.stream().distinct().toList()) {
            AdminUserRole link = new AdminUserRole();
            link.setAdminUserId(userId);
            link.setRoleId(roleId);
            link.setCreatedBy(operatorId);
            adminUserRoleMapper.insert(link);
        }
    }

    private List<Long> userIdsOfRole(Long roleId) {
        return adminUserRoleMapper.selectList(
                        new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getRoleId, roleId))
                .stream().map(AdminUserRole::getAdminUserId).toList();
    }

    private String appendReason(String remark, String reason) {
        String entry = "【停用】" + (reason == null || reason.isBlank() ? "（未填写原因）" : reason);
        return remark == null || remark.isBlank() ? entry : remark + "\n" + entry;
    }
}
