package com.manzhan.domain.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 管理端操作日志（表 {@code admin_operation_log}）。
 *
 * <p><b>刻意不继承 {@link com.manzhan.domain.entity.BaseEntity}</b>：
 * 本表「仅追加、不允许删除（仅归档）」，没有 {@code updated_at} / {@code version} / {@code deleted} 三列。
 *
 * <p>审计要求（PRD.md（管理端篇） ADM-A05）：管理端**每个写接口**必留痕；
 * 敏感字段（密码、证件号明文）写入 {@code requestParams} 前必须脱敏。
 */
@Getter
@Setter
@TableName("admin_operation_log")
public class AdminOperationLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 操作人 admin_user.id */
    private Long adminUserId;

    /** 操作人账号快照 */
    private String adminUsername;

    /** 模块（如「活动管理」） */
    private String module;

    /** 动作（如「上架活动」） */
    private String action;

    /** 命中的权限标识 */
    private String permCode;

    /** HTTP 方法 */
    private String requestMethod;

    /** 请求地址 */
    private String requestUrl;

    /** 请求参数 JSON（敏感字段脱敏） */
    private String requestParams;

    /** 修改前值 JSON */
    private String beforeValue;

    /** 修改后值 JSON */
    private String afterValue;

    /** 对象类型 */
    private String targetType;

    /** 对象主键 */
    private String targetId;

    /** 结果：SUCCESS / FAIL */
    private String result;

    /** 失败异常摘要 */
    private String errorMsg;

    /** 操作 IP */
    private String ip;

    /** User-Agent */
    private String userAgent;

    /** 耗时（毫秒） */
    private Integer duration;

    /** 操作时间（归档分区键） */
    private LocalDateTime operateTime;

    /** 落库时间 */
    private LocalDateTime createdAt;

    public static final String RESULT_SUCCESS = "SUCCESS";
    public static final String RESULT_FAIL = "FAIL";
}
