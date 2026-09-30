package com.manzhan.domain.user.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * C 端用户（表 {@code user}，唯一写入方：C 端；管理端只读 + 封禁，后续批次）。
 *
 * <p>手机号三列：cipher（AES-GCM 可还原）/ hash（HMAC 检索）/ mask（脱敏展示），
 * 管理端列表只展示 mask。
 */
@Getter
@Setter
@TableName("user")
public class User extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private String openid;

    /** 用户展示 ID（对外） */
    private String userNo;

    private String nickname;
    private String avatarUrl;

    /** 手机号密文（AES-GCM） */
    private String phoneCipher;

    /** 手机号 HMAC-SHA256（检索用） */
    private String phoneHash;

    /** 手机号脱敏展示（138****8888） */
    private String phoneMask;

    private String status;

    /**
     * 最近登录时间。
     *
     * <p>注意：本表实际列名是 {@code last_login_at}（见 {@code docs/schema.sql} 与 V1 迁移，
     * 第 57 行），而 {@code admin_user} 表的同名列才是 {@code last_login_time}。
     * 此前误写成 {@code lastLoginTime}，MyBatis-Plus 的下划线映射会去找 {@code last_login_time}，
     * 导致任何走全列 SELECT 的查询抛 SQL 错误 1054（例如用户列表接口）。
     * 字段名改为 {@code lastLoginAt} 后与列名对齐。
     */
    private LocalDateTime lastLoginAt;

    /** 封禁原因（ADM-J04） */
    private String banReason;

    /** 封禁到期时间，NULL = 永久 */
    private LocalDateTime banUntil;

    // ==================== 常量 ====================

    public static final String STATUS_NORMAL = "NORMAL";
    public static final String STATUS_BANNED = "BANNED";
    public static final String STATUS_CANCELLED = "CANCELLED";
}
