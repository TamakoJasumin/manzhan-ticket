package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 管理员账号（表 {@code admin_user}）。
 *
 * <p><b>唯一写入方：管理端</b>（{@code manzhan-api-admin}）。C 端启动类的
 * {@code @MapperScan} 刻意不含 {@code com.manzhan.domain.admin.mapper}，
 * 因此 C 端在启动期就不可能访问本表（见 ARCHITECTURE.md §5.1）。
 *
 * <p>与 C 端 {@code user} 表**物理分离**，两套令牌互不通用（ARCHITECTURE.md §4）。
 */
@Getter
@Setter
@TableName("admin_user")
public class AdminUser extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 登录账号，全局唯一 */
    private String username;

    /** BCrypt 加盐密码哈希（禁止 MD5 / 明文） */
    private String password;

    /** 昵称 */
    private String nickname;

    /** 真实姓名 */
    private String realName;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 头像 */
    private String avatarUrl;

    /** 账号状态：ENABLED 启用 / DISABLED 停用 / LOCKED 已锁定 */
    private String status;

    /** 是否超级管理员：true 时鉴权链直接放行全部，不校验权限集合；不可删除或停用 */
    private Boolean isSuper;

    /** 最近登录时间 */
    private LocalDateTime lastLoginTime;

    /** 最近登录 IP */
    private String lastLoginIp;

    /** 密码最近修改时间 */
    private LocalDateTime pwdUpdateTime;

    /** 是否强制下次登录修改密码（重置密码后置 true） */
    private Boolean needChangePwd;

    /** 备注 */
    private String remark;

    // ==================== 状态常量 ====================

    public static final String STATUS_ENABLED = "ENABLED";
    public static final String STATUS_DISABLED = "DISABLED";
    public static final String STATUS_LOCKED = "LOCKED";

    public boolean isEnabled() {
        return STATUS_ENABLED.equals(this.status);
    }

    public boolean isDisabled() {
        return STATUS_DISABLED.equals(this.status);
    }

    public boolean isSuperAdmin() {
        return Boolean.TRUE.equals(this.isSuper);
    }
}
