package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色（表 {@code admin_role}）。
 *
 * <p>预置六个角色（见 {@code V1__baseline.sql}「种子数据」节 / {@code V1__baseline.sql}）：
 * {@code SUPER_ADMIN} / {@code OPERATOR} / {@code AUDITOR} / {@code FINANCE} /
 * {@code VERIFIER} / {@code VIEWER}，均 {@code is_system = true} 不可删除。
 */
@Getter
@Setter
@TableName("admin_role")
public class AdminRole extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 角色编码，全局唯一（大写字母 + 下划线） */
    private String roleCode;

    /** 角色名称 */
    private String roleName;

    /** 描述 */
    private String description;

    /** 数据范围：本期固定 ALL */
    private String dataScope;

    /** 排序 */
    private Integer sort;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 是否系统内置（内置不可删除） */
    private Boolean isSystem;

    // ==================== 预置角色编码 ====================

    public static final String CODE_SUPER_ADMIN = "SUPER_ADMIN";
    public static final String CODE_OPERATOR = "OPERATOR";
    public static final String CODE_AUDITOR = "AUDITOR";
    public static final String CODE_FINANCE = "FINANCE";
    public static final String CODE_VERIFIER = "VERIFIER";
    public static final String CODE_VIEWER = "VIEWER";
}
