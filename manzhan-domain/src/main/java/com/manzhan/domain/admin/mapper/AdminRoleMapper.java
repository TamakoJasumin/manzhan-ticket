package com.manzhan.domain.admin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.admin.entity.AdminRole;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 角色 Mapper。
 *
 * <p>RBAC 的关联查询（管理员→角色）用注解 SQL 表达，避免为几张关联表引入 XML。
 * 注意 {@code admin_role_menu} / {@code admin_user_role} 是**无逻辑删除列**的关联表，
 * 因此查询条件里不能写 {@code deleted = 0}。
 */
public interface AdminRoleMapper extends BaseMapper<AdminRole> {

    /** 查管理员已绑定的角色（仅启用状态的、未删除的），用于签发令牌的 {@code roles} claim。 */
    @Select("""
            SELECT r.role_code
            FROM admin_user_role ur
            JOIN admin_role r ON r.id = ur.role_id
            WHERE ur.admin_user_id = #{adminUserId}
              AND r.deleted = 0
              AND r.status = 'ENABLED'
            ORDER BY r.sort, r.id
            """)
    List<String> selectRoleCodesByAdminId(@Param("adminUserId") Long adminUserId);

    /** 查管理员已绑定的角色 ID，用于汇总权限集合。 */
    @Select("""
            SELECT ur.role_id
            FROM admin_user_role ur
            JOIN admin_role r ON r.id = ur.role_id
            WHERE ur.admin_user_id = #{adminUserId}
              AND r.deleted = 0
              AND r.status = 'ENABLED'
            """)
    List<Long> selectRoleIdsByAdminId(@Param("adminUserId") Long adminUserId);
}
