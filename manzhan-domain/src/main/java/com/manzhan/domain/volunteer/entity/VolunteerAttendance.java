package com.manzhan.domain.volunteer.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 志愿者有效出勤流水（表 {@code volunteer_attendance}）。
 *
 * <p><b>仅追加、不启用逻辑删除</b>（与 {@code verify_record} 同范式，不继承 BaseEntity）。
 *
 * <p><b>有效出勤口径（BR-VOL-003）</b>：报名审核通过（{@code signup_record.status = APPROVED}）
 * <b>且</b>现场签到成功。写入挂点 = 两个签到事务的尾部：
 * <ul>
 *   <li>C 端自助签到 {@code SignupSubmitService#checkin}（source = CHECKIN_SELF）；</li>
 *   <li>管理端手工补签 {@code SignupService#manualCheckin}（source = CHECKIN_MANUAL）。</li>
 * </ul>
 * 仅 {@code signup_item.category = VOLUNTEER} 的报名项目才记出勤。
 *
 * <p><b>幂等</b>：{@code uk_volunteer_attendance_record(signup_record_id)} ——
 * 一次报名至多记一次出勤；服务层先查重 + 唯一键 DuplicateKey 兜底，双保险。
 */
@Getter
@Setter
@TableName("volunteer_attendance")
public class VolunteerAttendance implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 报名记录 signup_record.id（幂等锚点） */
    private Long signupRecordId;

    /** 志愿者 user.id */
    private Long userId;

    /** 活动 event.id */
    private Long eventId;

    /** 报名项目 signup_item.id（category = VOLUNTEER） */
    private Long signupItemId;

    /** 签到成功时刻 */
    private LocalDateTime attendedAt;

    /** 出勤来源：CHECKIN_SELF C 端自助 / CHECKIN_MANUAL 管理端补签 */
    private String source;

    /** 创建时间（DB 默认 CURRENT_TIMESTAMP） */
    private LocalDateTime createdAt;

    /** 创建人（自助签到为本人 user.id / 补签为 admin_user.id） */
    private Long createdBy;

    // ==================== source 常量 ====================

    /** C 端自助签到 */
    public static final String SOURCE_CHECKIN_SELF = "CHECKIN_SELF";

    /** 管理端手工补签 */
    public static final String SOURCE_CHECKIN_MANUAL = "CHECKIN_MANUAL";
}
