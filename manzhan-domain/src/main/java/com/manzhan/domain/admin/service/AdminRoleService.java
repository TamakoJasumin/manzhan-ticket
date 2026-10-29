package com.manzhan.domain.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.admin.entity.AdminMenu;
import com.manzhan.domain.admin.entity.AdminRole;
import com.manzhan.domain.admin.entity.AdminRoleMenu;
import com.manzhan.domain.admin.entity.AdminUserRole;
import com.manzhan.domain.admin.error.AdminErrorCode;
import com.manzhan.domain.admin.mapper.AdminMenuMapper;
import com.manzhan.domain.admin.mapper.AdminRoleMapper;
import com.manzhan.domain.admin.mapper.AdminRoleMenuMapper;
import com.manzhan.domain.admin.mapper.AdminUserRoleMapper;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 角色与菜单/权限点领域服务（SYS-08 ~ SYS-16，ADM-A03/A04）。
 *
 * <p>职责边界：{@code admin_role} / {@code admin_menu} / {@code admin_role_menu}
 * 三张表的持久化与业务守卫。角色分页（SYS-07）与角色-账号关联查询仍在
 * {@link AdminAccountService}（其数据视角是「账号」），本类视角是「角色与菜单」。
 *
 * <p><b>已知取舍（权限生效时机）</b>：当前 {@code perms} 编在 JWT claims 里，
 * SYS-12 改绑角色菜单后，已登录用户的权限在其<b>下次登录</b>时生效；
 * 契约描述的「清理 Redis 权限缓存立即生效」待权限缓存层落地后补齐（见代码内 TODO）。
 */
@Service
public class AdminRoleService {

    /** 角色编码规则：大写字母 + 下划线（SYS-08 前置条件） */
    private static final Pattern ROLE_CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]*$");

    /** 启用状态（admin_role.status 与 admin_menu.status 同一口径） */
    private static final String STATUS_ENABLED = "ENABLED";

    /** 权限标识规则：adm:{模块}:{动作}（schema.sql admin_menu.perm_code 注释） */
    private static final Pattern PERM_CODE_PATTERN = Pattern.compile("^adm:[a-z0-9-]+:[a-z0-9-]+$");

    private final AdminRoleMapper adminRoleMapper;
    private final AdminMenuMapper adminMenuMapper;
    private final AdminRoleMenuMapper adminRoleMenuMapper;
    private final AdminUserRoleMapper adminUserRoleMapper;

    public AdminRoleService(AdminRoleMapper adminRoleMapper,
                            AdminMenuMapper adminMenuMapper,
                            AdminRoleMenuMapper adminRoleMenuMapper,
                            AdminUserRoleMapper adminUserRoleMapper) {
        this.adminRoleMapper = adminRoleMapper;
        this.adminMenuMapper = adminMenuMapper;
        this.adminRoleMenuMapper = adminRoleMenuMapper;
        this.adminUserRoleMapper = adminUserRoleMapper;
    }

    // ==================== 角色 CRUD（SYS-08/09/10） ====================

    /** SYS-08：新增角色。roleCode 唯一且满足大写字母+下划线；roleName 唯一。 */
    @Transactional
    public Long createRole(Long operatorId, String roleCode, String roleName,
                           String description, Integer sort, String status) {
        if (!ROLE_CODE_PATTERN.matcher(roleCode).matches()) {
            throw new BizException(40002, "角色编码须为大写字母开头的字母/数字/下划线组合");
        }
        assertRoleFree(roleCode, roleName, null);
        AdminRole role = new AdminRole();
        role.setRoleCode(roleCode);
        role.setRoleName(roleName);
        role.setDescription(description);
        role.setSort(sort == null ? 0 : sort);
        role.setStatus(status == null || status.isBlank() ? STATUS_ENABLED : status);
        role.setDataScope("ALL"); // 本期固定 ALL（契约 §5.2 SYS-07 dataScope 说明）
        role.setIsSystem(false);
        role.setCreatedBy(operatorId);
        role.setUpdatedBy(operatorId);
        adminRoleMapper.insert(role);
        return role.getId();
    }

    /** SYS-09：编辑角色。系统内置角色 roleCode 不可改（本接口不含 roleCode 字段）；乐观锁。 */
    @Transactional
    public void updateRole(Long operatorId, Long id, String roleName, String description,
                           Integer sort, String status, Long version) {
        AdminRole role = requireRole(id);
        assertRoleFree(null, roleName, id);
        role.setRoleName(roleName);
        role.setDescription(description);
        role.setSort(sort);
        role.setStatus(status);
        role.setVersion(version);
        role.setUpdatedBy(operatorId);
        if (adminRoleMapper.updateById(role) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    /** SYS-10：删除角色。系统内置 / 已被账号引用均拒绝；连带清理 role_menu 关联。 */
    @Transactional
    public void deleteRole(Long id) {
        AdminRole role = requireRole(id);
        if (Boolean.TRUE.equals(role.getIsSystem())) {
            throw new BizException(AdminErrorCode.ROLE_SYSTEM_PROTECTED);
        }
        Long refs = adminUserRoleMapper.selectCount(
                new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getRoleId, id));
        if (refs != null && refs > 0) {
            throw new BizException(AdminErrorCode.ROLE_IN_USE);
        }
        adminRoleMapper.deleteById(id); // 逻辑删除（BaseEntity @TableLogic）
        adminRoleMenuMapper.delete(
                new LambdaQueryWrapper<AdminRoleMenu>().eq(AdminRoleMenu::getRoleId, id));
    }

    // ==================== 角色-菜单绑定（SYS-11/12） ====================

    /** SYS-11：角色已绑定的菜单/权限点 ID 集合。 */
    public List<Long> menuIdsOfRole(Long roleId) {
        requireRole(roleId);
        return adminRoleMenuMapper.selectList(
                        new LambdaQueryWrapper<AdminRoleMenu>().eq(AdminRoleMenu::getRoleId, roleId))
                .stream().map(AdminRoleMenu::getMenuId).toList();
    }

    /** 某角色是否系统内置（SYS-11 的 isSystem 字段）。 */
    public boolean isSystemRole(Long roleId) {
        return Boolean.TRUE.equals(requireRole(roleId).getIsSystem());
    }

    /** SYS-12：全量覆盖角色的菜单/权限点。系统内置角色拒绝。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public void assignMenus(Long operatorId, Long roleId, List<Long> menuIds) {
        requireRole(roleId);
        if (Boolean.TRUE.equals(requireRole(roleId).getIsSystem())) {
            throw new BizException(AdminErrorCode.ROLE_SYSTEM_PROTECTED);
        }
        if (menuIds != null && !menuIds.isEmpty()) {
            List<Long> distinct = menuIds.stream().distinct().toList();
            if (adminMenuMapper.selectBatchIds(distinct).size() != distinct.size()) {
                throw new BizException(CommonErrorCode.NOT_FOUND);
            }
        }
        // TODO 权限缓存层落地后：此处应清理持有该角色的在线账号的权限缓存（契约 SYS-12）
        adminRoleMenuMapper.delete(
                new LambdaQueryWrapper<AdminRoleMenu>().eq(AdminRoleMenu::getRoleId, roleId));
        if (menuIds == null) {
            return;
        }
        for (Long menuId : menuIds.stream().distinct().toList()) {
            AdminRoleMenu link = new AdminRoleMenu();
            link.setRoleId(roleId);
            link.setMenuId(menuId);
            link.setCreatedBy(operatorId);
            adminRoleMenuMapper.insert(link);
        }
    }

    // ==================== 菜单 / 权限点（SYS-13 ~ SYS-16） ====================

    /**
     * SYS-13：全量菜单扁平列表（过滤条件可选），由应用层组树。
     *
     * <p><b>过滤时必须补齐祖先链</b>（2026-10-28 修）：控制器 `SystemMenuController#tree`
     * 的契约是「过滤后保留命中节点及祖先链」，而组树逻辑把「父节点不在结果集里」的
     * 节点**当成根节点**。若这里只返回命中的行，按 `menuType=BUTTON` 筛就会得到
     * 117 个平铺的权限点、`keyword` 搜索也会把层级压平 —— 与接口文档不符，
     * 「菜单权限」页的筛选框会直接踩到。
     *
     * <p>做法：先按条件查命中行，再把每个命中节点的祖先逐级补进来（菜单表只有 167 行，
     * 一次全量读取代价可忽略），最后按 (sort, id) 排序交给组树。
     */
    public List<AdminMenu> listMenus(String keyword, String menuType, String status) {
        LambdaQueryWrapper<AdminMenu> wrapper = new LambdaQueryWrapper<>();
        boolean filtering = false;
        if (keyword != null && !keyword.isBlank()) {
            wrapper.and(w -> w.like(AdminMenu::getMenuName, keyword)
                    .or().like(AdminMenu::getPermCode, keyword));
            filtering = true;
        }
        if (menuType != null && !menuType.isBlank()) {
            wrapper.eq(AdminMenu::getMenuType, menuType);
            filtering = true;
        }
        if (status != null && !status.isBlank()) {
            wrapper.eq(AdminMenu::getStatus, status);
            filtering = true;
        }
        wrapper.orderByAsc(AdminMenu::getSort).orderByAsc(AdminMenu::getId);
        List<AdminMenu> matched = adminMenuMapper.selectList(wrapper);
        if (!filtering) {
            return matched;
        }

        // 补祖先链：命中节点可能是 BUTTON（父 = DIR）或 MENU（父 = DIR），逐级上溯
        List<AdminMenu> all = adminMenuMapper.selectList(
                new LambdaQueryWrapper<AdminMenu>()
                        .orderByAsc(AdminMenu::getSort)
                        .orderByAsc(AdminMenu::getId));
        Map<Long, AdminMenu> byId = new HashMap<>(all.size() * 2);
        for (AdminMenu menu : all) {
            byId.put(menu.getId(), menu);
        }
        Set<Long> keep = new HashSet<>();
        for (AdminMenu menu : matched) {
            keep.add(menu.getId());
            Long parentId = menu.getParentId();
            // 防御环引用（历史脏数据）：最多上溯 16 层
            int guard = 0;
            while (parentId != null && parentId != AdminMenu.ROOT_PARENT_ID
                    && keep.add(parentId) && guard++ < 16) {
                AdminMenu parent = byId.get(parentId);
                parentId = parent == null ? null : parent.getParentId();
            }
        }
        return all.stream().filter(m -> keep.contains(m.getId())).toList();
    }

    /** SYS-14：新增菜单/权限点。permCode 全局唯一；MENU 必填 routePath、BUTTON 必填 permCode。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public Long createMenu(Long operatorId, Long parentId, String menuName, String menuType,
                           String routePath, String component, String permCode, String icon,
                           Integer sort, Boolean visible, String status) {
        validateMenuFields(parentId, menuType, routePath, permCode, null);
        AdminMenu menu = new AdminMenu();
        menu.setParentId(parentId);
        menu.setMenuName(menuName);
        menu.setMenuType(menuType);
        menu.setRoutePath(routePath);
        menu.setComponent(component);
        menu.setPermCode(permCode);
        menu.setIcon(icon);
        menu.setSort(sort == null ? 0 : sort);
        menu.setVisible(visible == null || visible);
        menu.setStatus(status == null || status.isBlank() ? AdminMenu.STATUS_ENABLED : status);
        menu.setCreatedBy(operatorId);
        menu.setUpdatedBy(operatorId);
        adminMenuMapper.insert(menu);
        return menu.getId();
    }

    /** SYS-15：编辑菜单/权限点（乐观锁；支持只调 parentId+sort 的拖拽排序）。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public void updateMenu(Long operatorId, Long id, Long parentId, String menuName, String menuType,
                           String routePath, String component, String permCode, String icon,
                           Integer sort, Boolean visible, String status, Long version) {
        AdminMenu menu = requireMenu(id);
        boolean fullEdit = menuName != null || menuType != null;
        if (fullEdit) {
            validateMenuFields(parentId, menuType != null ? menuType : menu.getMenuType(),
                    routePath, permCode, id);
            menu.setMenuName(menuName != null ? menuName : menu.getMenuName());
            menu.setMenuType(menuType != null ? menuType : menu.getMenuType());
            menu.setRoutePath(routePath);
            menu.setComponent(component);
            menu.setPermCode(permCode);
            menu.setIcon(icon);
            if (visible != null) {
                menu.setVisible(visible);
            }
            if (status != null && !status.isBlank()) {
                menu.setStatus(status);
            }
            if (parentId != null) {
                menu.setParentId(parentId);
            }
        }
        if (sort != null) {
            menu.setSort(sort);
        }
        if (version != null) {
            menu.setVersion(version);
        }
        menu.setUpdatedBy(operatorId);
        if (adminMenuMapper.updateById(menu) == 0) {
            throw new BizException(CommonErrorCode.CONCURRENT_CONFLICT);
        }
    }

    /** SYS-16：删除菜单。有子节点 / 被角色引用均拒绝。 */
    @CacheEvict(value = AdminRbacService.NAV_MENU_CACHE, allEntries = true)
    @Transactional
    public void deleteMenu(Long id) {
        requireMenu(id);
        Long children = adminMenuMapper.selectCount(
                new LambdaQueryWrapper<AdminMenu>().eq(AdminMenu::getParentId, id));
        if (children != null && children > 0) {
            throw new BizException(AdminErrorCode.MENU_HAS_CHILDREN);
        }
        Long refs = adminRoleMenuMapper.selectCount(
                new LambdaQueryWrapper<AdminRoleMenu>().eq(AdminRoleMenu::getMenuId, id));
        if (refs != null && refs > 0) {
            throw new BizException(AdminErrorCode.MENU_IN_USE);
        }
        adminMenuMapper.deleteById(id); // 逻辑删除
    }

    // ==================== 内部工具 ====================

    private AdminRole requireRole(Long id) {
        AdminRole role = adminRoleMapper.selectById(id);
        if (role == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return role;
    }

    private AdminMenu requireMenu(Long id) {
        AdminMenu menu = adminMenuMapper.selectById(id);
        if (menu == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return menu;
    }

    /** 角色编码/名称唯一性校验（排除自身 id）。 */
    private void assertRoleFree(String roleCode, String roleName, Long excludeId) {
        Long count = adminRoleMapper.selectCount(
                new LambdaQueryWrapper<AdminRole>()
                        .ne(excludeId != null, AdminRole::getId, excludeId)
                        .and(w -> {
                            if (roleCode != null) {
                                w.eq(AdminRole::getRoleCode, roleCode);
                            }
                            if (roleName != null) {
                                w.or().eq(AdminRole::getRoleName, roleName);
                            }
                        }));
        if (count != null && count > 0) {
            throw new BizException(AdminErrorCode.ROLE_DUPLICATED);
        }
    }

    /** SYS-14/15 的类型-字段匹配与唯一性校验。 */
    private void validateMenuFields(Long parentId, String menuType, String routePath,
                                    String permCode, Long excludeId) {
        if (!Objects.equals(parentId, AdminMenu.ROOT_PARENT_ID)) {
            // 父级必须是 DIR（目录）——MENU/BUTTON 下不允许再挂子节点
            AdminMenu parent = adminMenuMapper.selectById(parentId);
            if (parent == null) {
                throw new BizException(CommonErrorCode.NOT_FOUND);
            }
            if (!AdminMenu.TYPE_DIR.equals(parent.getMenuType())) {
                throw new BizException(40002, "父级必须是目录（DIR）类型");
            }
        }
        switch (menuType) {
            case AdminMenu.TYPE_MENU -> {
                if (routePath == null || routePath.isBlank()) {
                    throw new BizException(40002, "菜单（MENU）类型必须填写路由路径");
                }
            }
            case AdminMenu.TYPE_BUTTON -> {
                if (permCode == null || permCode.isBlank()) {
                    throw new BizException(40002, "按钮/权限点（BUTTON）类型必须填写权限标识");
                }
                if (!PERM_CODE_PATTERN.matcher(permCode).matches()) {
                    throw new BizException(40002, "权限标识格式须为 adm:{模块}:{动作}");
                }
            }
            case AdminMenu.TYPE_DIR -> {
                // 目录无额外必填
            }
            default -> throw new BizException(40002, "未知的菜单类型：" + menuType);
        }
        if (permCode != null && !permCode.isBlank()) {
            Long count = adminMenuMapper.selectCount(
                    new LambdaQueryWrapper<AdminMenu>()
                            .eq(AdminMenu::getPermCode, permCode)
                            .ne(excludeId != null, AdminMenu::getId, excludeId));
            if (count != null && count > 0) {
                throw new BizException(AdminErrorCode.PERM_CODE_EXISTS);
            }
        }
    }
}
