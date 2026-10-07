package com.manzhan.domain.signup.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 报名记录（表 {@code signup_record}，写入方：C 端提交 / 管理端审核与补签）。
 *
 * <p>状态：PENDING 申请中 / APPROVED 已通过 / RETURNED 已退回（可重提）/ REJECTED 未通过。
 * 审核意见在「退回 / 未通过」时必填。
 */
@Getter
@Setter
@TableName("signup_record")
public class SignupRecord extends BaseEntity {

    private static final long serialVersionUID = 1L;

    private String signupNo;
    private Long signupItemId;
    private Long eventId;
    private Long userId;

    private Long realnameId;
    private String realnameMask;

    /** 报名表单提交值 JSON */
    private String formData;

    private String status;

    private Long auditorId;
    private String auditorName;
    private LocalDateTime auditTime;
    private String auditOpinion;
    private Integer returnCount;

    private Boolean checkedIn;
    private LocalDateTime checkinTime;
    private Long checkinAdminId;

    /** 签到方式：SELF 自助 / ADMIN 手工补签 */
    private String checkinType;

    private String notifyStatus;

    // ==================== 常量 ====================

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_RETURNED = "RETURNED";
    public static final String STATUS_REJECTED = "REJECTED";

    // ==================== 订阅消息推送状态常量 ====================

    /** 未推送（列默认值） */
    public static final String NOTIFY_NOT_SENT = "NOT_SENT";

    /** 已推送 */
    public static final String NOTIFY_SENT = "SENT";

    /** 推送失败 */
    public static final String NOTIFY_FAILED = "FAILED";

    // ==================== 签到方式常量 ====================

    /** 自助签到 */
    public static final String CHECKIN_SELF = "SELF";

    /** 管理端手工补签 */
    public static final String CHECKIN_ADMIN = "ADMIN";
}
