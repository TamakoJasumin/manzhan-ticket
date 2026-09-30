package com.manzhan.domain.signup.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 报名签到流水（表 {@code signup_checkin}，V11 迁移新建；SIG-12/13，ADM-H07）。
 *
 * <p>{@code signup_record} 上已有 {@code checked_in / checkin_time /
 * checkin_admin_id / checkin_type} 四个「当前状态」字段；本表是<b>签到流水</b>
 * （一次报名可多次补签 / 撤销，均留痕），与状态字段互补而非替代：
 * 状态字段服务高频查询，流水服务审计追溯。
 */
@Getter
@Setter
@TableName("signup_checkin")
public class SignupCheckin extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 报名记录 signup_record.id */
    private Long signupRecordId;

    /** 报名项目 signup_item.id（冗余，便于按项目统计） */
    private Long signupItemId;

    /** 活动 event.id（冗余，便于按活动统计） */
    private Long eventId;

    /** 场次 event_session.id */
    private Long sessionId;

    /** 签到用户 user.id */
    private Long userId;

    /** 签到方式：SELF 自助扫码 / ADMIN 手工补签 / REVOKE 撤销签到 */
    private String checkinType;

    /** 签到码（自助扫码时为签到码值） */
    private String checkinCode;

    /** 签到时间 */
    private LocalDateTime checkinTime;

    /** 操作人 admin_user.id（手工补签 / 撤销时非空） */
    private Long checkinAdminId;

    /** 签到备注（手工补签必填原因，SIG-13） */
    private String checkinRemark;

    /** 状态：CHECKED_IN 已签到 / CANCELLED 已取消 */
    private String status;

    private String remark;

    // ==================== 常量 ====================

    public static final String STATUS_CHECKED_IN = "CHECKED_IN";
    public static final String STATUS_CANCELLED = "CANCELLED";

    public static final String TYPE_SELF = "SELF";
    public static final String TYPE_ADMIN = "ADMIN";
    public static final String TYPE_REVOKE = "REVOKE";
}
