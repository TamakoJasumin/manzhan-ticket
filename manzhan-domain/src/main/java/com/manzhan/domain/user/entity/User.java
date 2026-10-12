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

    /**
     * 微信开放平台 unionid（绑定开放平台账号后才有）。
     *
     * <p>可为 null：未绑定开放平台、或用户尚未授权过。索引 {@code idx_user_unionid}。
     */
    private String unionid;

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
     * <p>注意：本表实际列名是 {@code last_login_at}（见 {@code V1__baseline.sql} 与 V1 迁移，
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

    /**
     * 是否已完成实名：0 否 / 1 是。
     *
     * <p><b>冗余字段</b>（schema.sql 明示「冗余，加速购票前置校验」）：
     * 由 {@code RealnameUserService} 在实名增删时同步维护。
     * 冗余的价值是把「是否可购票」的判定从「查实名表」降为「读用户行」——
     * 每次下单都要判，不值得多一次查询。
     *
     * <p><b>不一致时的处置</b>：{@code UserAccountService#requireRealnameVerified}
     * 会以实名表的实际条数兜底并顺手修正本字段，故冗余位失真不会造成越权下单。
     */
    private Boolean realnameVerified;

    /** 注册来源：MINIAPP 微信小程序 */
    private String registerSource;

    // ==================== 常量 ====================

    public static final String STATUS_NORMAL = "NORMAL";
    public static final String STATUS_BANNED = "BANNED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    /** 注册来源：微信小程序 */
    public static final String REGISTER_SOURCE_MINIAPP = "MINIAPP";
}
