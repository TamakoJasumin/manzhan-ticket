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
 * 管理员-角色关联（表 {@code admin_user_role}）。
 *
 * <p>纯关联表：只有 id / admin_user_id / role_id / created_at / created_by 五列，
 * <b>不继承 {@link BaseEntity}</b>（无 updated_at、version、deleted，与 schema.sql 一致）。
 * 全量覆盖式写入（SYS-06 幂等语义）：先删后插。
 */
@Getter
@Setter
@TableName("admin_user_role")
public class AdminUserRole implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 主键：雪花 ID */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 管理员 admin_user.id */
    private Long adminUserId;

    /** 角色 admin_role.id（支持一人多角色） */
    private Long roleId;

    /** 创建时间 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 创建人 admin_user.id */
    private Long createdBy;
}
