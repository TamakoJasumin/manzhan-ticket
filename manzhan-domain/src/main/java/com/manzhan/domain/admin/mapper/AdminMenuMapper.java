package com.manzhan.domain.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.admin.entity.AdminMenu;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 菜单 / 权限点 Mapper。
 *
 * <p>导航树只取 {@code DIR} / {@code MENU} 两类（契约 API-AUTH-04：
 * 「仅 {@code menu_type ∈ {DIR, MENU}} 且 {@code visible = 1} 且 {@code status = ENABLED}」），
 * {@code BUTTON} 是按钮权限点、不进导航。
 */
public interface AdminMenuMapper extends BaseMapper<AdminMenu> {

    /** 汇总多个角色的权限标识（去重）。 */
    @Select("""
            <script>
            SELECT DISTINCT m.perm_code
            FROM admin_menu m
            JOIN admin_role_menu rm ON rm.menu_id = m.id
            WHERE m.deleted = 0
              AND m.perm_code IS NOT NULL
              AND m.status = 'ENABLED'
              AND rm.role_id IN
              <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY m.perm_code
            </script>
            """)
    List<String> selectPermCodesByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    /** 按角色集合取导航菜单（DIR + MENU，去重）。 */
    @Select("""
            <script>
            SELECT DISTINCT m.*
            FROM admin_menu m
            JOIN admin_role_menu rm ON rm.menu_id = m.id
            WHERE m.deleted = 0
              AND m.menu_type IN ('DIR', 'MENU')
              AND m.visible = 1
              AND m.status = 'ENABLED'
              AND rm.role_id IN
              <foreach collection="roleIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY m.parent_id, m.sort, m.id
            </script>
            """)
    List<AdminMenu> selectNavMenusByRoleIds(@Param("roleIds") Collection<Long> roleIds);

    /**
     * 超管专用：取全部导航菜单。
     *
     * <p>超管虽在鉴权链上直接放行、不读权限集合，但**前端导航树仍需完整菜单**
     * （前端只认 {@code menus} 字段），因此这里不做角色过滤。
     */
    @Select("""
            SELECT *
            FROM admin_menu
            WHERE deleted = 0
              AND menu_type IN ('DIR', 'MENU')
              AND visible = 1
              AND status = 'ENABLED'
            ORDER BY parent_id, sort, id
            """)
    List<AdminMenu> selectAllNavMenus();
}
