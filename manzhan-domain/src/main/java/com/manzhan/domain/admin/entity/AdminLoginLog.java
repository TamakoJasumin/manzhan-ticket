package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 管理员登录日志（表 {@code admin_login_log}）。
 *
 * <p><b>刻意不继承 {@link com.manzhan.domain.entity.BaseEntity}</b>：
 * 本表是「仅追加」的日志表，没有 {@code updated_at} / {@code version} / {@code deleted} 三列
 * （见 ARCHITECTURE.md（数据模型篇）§5.7 的通用约定与 V1__baseline.sql 的该表 DDL）。
 * 若继承 BaseEntity，MyBatis-Plus 会为不存在的列生成 SQL 而报错。
 */
@Getter
@Setter
@TableName("admin_login_log")
public class AdminLoginLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 管理员 ID（账号不存在时为空） */
    private Long adminUserId;

    /** 尝试登录的账号 */
    private String username;

    /** 类型：LOGIN 登录 / LOGOUT 登出 */
    private String loginType;

    /** 结果：SUCCESS 成功 / FAIL 失败 */
    private String result;

    /** 失败原因 */
    private String failReason;

    /** 登录 IP */
    private String ip;

    /** 归属地（是否接 IP 库待确认） */
    private String location;

    /** User-Agent */
    private String userAgent;

    /** 登录时间 */
    private LocalDateTime loginTime;

    /** 落库时间 */
    private LocalDateTime createdAt;

    public static final String TYPE_LOGIN = "LOGIN";
    public static final String TYPE_LOGOUT = "LOGOUT";
    public static final String RESULT_SUCCESS = "SUCCESS";
    public static final String RESULT_FAIL = "FAIL";
}
