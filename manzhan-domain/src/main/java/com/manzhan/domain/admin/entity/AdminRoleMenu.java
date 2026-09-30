package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色-菜单关联（表 {@code admin_role_menu}）。
 *
 * <p>纯关联表：id / role_id / menu_id / created_at / created_by 五列，
 * <b>不继承 {@link BaseEntity}</b>（与 schema.sql 一致）。SYS-12 全量覆盖式写入：先删后插。
 */
@Getter
@Setter
@TableName("admin_role_menu")
public class AdminRoleMenu implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键：雪花 ID */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 角色 admin_role.id */
    private Long roleId;

    /** 菜单 / 权限点 admin_menu.id */
    private Long menuId;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 创建人 admin_user.id */
    private Long createdBy;
}
