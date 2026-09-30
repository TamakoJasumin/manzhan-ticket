package com.manzhan.domain.admin.service;

import com.manzhan.domain.admin.entity.AdminMenu;
import com.manzhan.domain.admin.mapper.AdminMenuMapper;
import com.manzhan.domain.admin.mapper.AdminRoleMapper;
import com.manzhan.domain.admin.model.MenuNode;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RBAC 查询服务：角色、权限集合、导航菜单树。
 *
 * <p>只读、无事务副作用。超管的特殊口径集中在这里，避免散落到各处：
 * <ul>
 *   <li><b>权限集合</b>：超管返回 {@code ["*"]}（契约 API-AUTH-04 明示），
 *       前端据此放开全部按钮；鉴权链另对 {@code is_super} 直接放行，不依赖该集合。</li>
 *   <li><b>菜单树</b>：超管取**全部** DIR/MENU（不按角色过滤），
 *       否则超管登录后导航会是空的 —— 前端只认 {@code menus} 字段。</li>
 * </ul>
 */
@Service
public class AdminRbacService {

    /** 超管权限通配符（契约 API-AUTH-04） */
    public static final String PERM_WILDCARD = "*";

    /**
     * 导航菜单树缓存名。
     *
     * <p>菜单是静态配置，按「超管取全部 / 普通管理员按账号」缓存；
     * 任意菜单 / 角色 / 账号-角色变更都经 {@code @CacheEvict(allEntries = true)} 整体失效
     * （见 AdminRoleService、AdminAccountService 的写方法）。
     */
    public static final String NAV_MENU_CACHE = "nav:menu";

    private final AdminRoleMapper adminRoleMapper;
    private final AdminMenuMapper adminMenuMapper;

    public AdminRbacService(AdminRoleMapper adminRoleMapper, AdminMenuMapper adminMenuMapper) {
        this.adminRoleMapper = adminRoleMapper;
        this.adminMenuMapper = adminMenuMapper;
    }

    /** 管理员的角色编码集合。 */
    public List<String> rolesOf(Long adminUserId) {
        return adminRoleMapper.selectRoleCodesByAdminId(adminUserId);
    }

    /**
     * 管理员的权限标识集合。
     *
     * @param isSuper 超管直接返回 {@code ["*"]}
     */
    public List<String> permsOf(Long adminUserId, boolean isSuper) {
        if (isSuper) {
            return List.of(PERM_WILDCARD);
        }
        List<Long> roleIds = adminRoleMapper.selectRoleIdsByAdminId(adminUserId);
        if (roleIds.isEmpty()) {
            return List.of();
        }
        return adminMenuMapper.selectPermCodesByRoleIds(roleIds);
    }

    /**
     * 导航菜单树。
     *
     * <p>结果按 {@code isSuper} 区分缓存：超管共享 {@code ALL} 一份，普通管理员按账号各自缓存。
     * 缓存命中时不查库；仅在缓存未命中时走只读事务取数（避免每次请求都打非事务 SqlSession 日志）。
     *
     * @param isSuper 超管取全部 DIR/MENU，其余按角色过滤
     */
    @Cacheable(value = NAV_MENU_CACHE, key = "#isSuper ? 'ALL' : #adminUserId")
    @Transactional(readOnly = true)
    public List<MenuNode> menuTreeOf(Long adminUserId, boolean isSuper) {
        List<AdminMenu> flat;
        if (isSuper) {
            flat = adminMenuMapper.selectAllNavMenus();
        } else {
            List<Long> roleIds = adminRoleMapper.selectRoleIdsByAdminId(adminUserId);
            if (roleIds.isEmpty()) {
                return new ArrayList<>();
            }
            flat = adminMenuMapper.selectNavMenusByRoleIds(roleIds);
        }
        return buildTree(flat);
    }

    /**
     * 扁平列表 → 树。
     *
     * <p>做法：先按 id 建索引并保持查询时的排序（{@code parent_id, sort}），
     * 再挂到父节点上。找不到父节点的（如父目录被停用）**丢弃而非提升为根**，
     * 避免出现「子页面跑到导航第一层」的错乱。
     */
    private List<MenuNode> buildTree(List<AdminMenu> flat) {
        Map<Long, MenuNode> nodes = new LinkedHashMap<>();
        for (AdminMenu menu : flat) {
            nodes.put(menu.getId(), toNode(menu));
        }
        List<MenuNode> roots = new ArrayList<>();
        for (MenuNode node : nodes.values()) {
            Long parentId = node.getParentId();
            if (parentId == null || parentId == AdminMenu.ROOT_PARENT_ID) {
                roots.add(node);
                continue;
            }
            MenuNode parent = nodes.get(parentId);
            if (parent == null) {
                continue;
            }
            parent.getChildren().add(node);
        }
        sortRecursively(roots);
        return roots;
    }

    private void sortRecursively(List<MenuNode> nodes) {
        nodes.sort(Comparator.comparing(MenuNode::getSort, Comparator.nullsLast(Integer::compareTo))
                .thenComparing(MenuNode::getId));
        for (MenuNode node : nodes) {
            if (!node.getChildren().isEmpty()) {
                sortRecursively(node.getChildren());
            }
        }
    }

    private MenuNode toNode(AdminMenu menu) {
        MenuNode node = new MenuNode();
        node.setId(menu.getId());
        node.setParentId(menu.getParentId());
        node.setMenuName(menu.getMenuName());
        node.setMenuType(menu.getMenuType());
        node.setRoutePath(menu.getRoutePath());
        node.setComponent(menu.getComponent());
        node.setIcon(menu.getIcon());
        node.setSort(menu.getSort());
        return node;
    }
}
