package com.manzhan.domain.volunteer.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 志愿者档案（表 {@code volunteer_profile}）。
 *
 * <p><b>三条硬口径（BR-VOL-001 ~ 004，2026-10-13 用户裁决）</b>：
 * <ol>
 *   <li><b>全局实体、一人一档</b>：挂主办方、不绑活动（无 event_id），
 *       {@code uk_volunteer_profile_user(user_id)} 兜底；每场活动再走「报名 + 排班」。</li>
 *   <li><b>等级不落列</b>：0–2 次有效出勤 = 新志愿者 / ≥3 次 = 老志愿者，
 *       由 {@code attendance_count} 派生（阈值参数 {@code manzhan.biz.volunteer.elite-threshold}）；
 *       等级只影响报名优先级排序与老志愿者免审快速通道，<b>无荣誉展示</b>。</li>
 *   <li><b>拉黑 = 档案整体 BLACKLISTED</b>：禁再报名志愿者、出勤停止累计、资格失效；
 *       <b>不触达 pass / order / ticket</b> —— 购票入场完全不受影响（BR-VOL-006）。
 *       拉黑不删档（仅切 status），解除拉黑后出勤累计保留、等级按累计值恢复。</li>
 * </ol>
 *
 * <p><b>专属资格标识（exclusive_qualified）由系统自动维护</b>：
 * 满 3 次且无违规且在册 → 1；记违规 / 拉黑 → 自动熄灭；解除后重算恢复（BR-VOL-004 / 005）。
 * 资格不失效、不降级 —— 唯一熄灭途径是违规与拉黑。
 */
@Getter
@Setter
@TableName("volunteer_profile")
public class VolunteerProfile extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 档案主人 user.id（一人一档） */
    private Long userId;

    /** 建档实名 realname.id（取志愿者报名实名的快照来源） */
    private Long realnameId;

    /** 姓名脱敏快照 */
    private String realnameMask;

    /** 累计有效出勤次数（缓存，由 volunteer_attendance 流水驱动） */
    private Integer attendanceCount;

    /** 违规次数（管理端手工记违规累加） */
    private Integer violationCount;

    /** 专属资格标识：0 未点亮 / 1 已点亮（recalc 驱动，不手工改） */
    private Boolean exclusiveQualified;

    /** 档案状态：ACTIVE 在册 / BLACKLISTED 已拉黑 */
    private String status;

    /** 拉黑原因（拉黑时必填） */
    private String blacklistReason;

    /** 拉黑时间 */
    private LocalDateTime blacklistedAt;

    /** 首次有效出勤时间 */
    private LocalDateTime firstAttendanceTime;

    /** 最近有效出勤时间 */
    private LocalDateTime lastAttendanceTime;

    /** 备注 */
    private String remark;

    // ==================== status 二值常量 ====================

    /** 在册 */
    public static final String STATUS_ACTIVE = "ACTIVE";

    /** 已拉黑（禁报名志愿者 / 停累计 / 资格失效；购票不受影响） */
    public static final String STATUS_BLACKLISTED = "BLACKLISTED";

    // ==================== 等级派生常量（不落列） ====================

    /** 新志愿者（有效出勤 &lt; 阈值，默认 0–2 次） */
    public static final String LEVEL_NEW = "NEW";

    /** 老志愿者（有效出勤 ≥ 阈值，默认 ≥3 次） */
    public static final String LEVEL_SENIOR = "SENIOR";

    public static boolean isActive(VolunteerProfile profile) {
        return profile != null && STATUS_ACTIVE.equals(profile.getStatus());
    }
}
