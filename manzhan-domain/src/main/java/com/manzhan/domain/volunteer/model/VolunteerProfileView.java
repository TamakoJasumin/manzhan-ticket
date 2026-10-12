package com.manzhan.domain.volunteer.model;

import java.time.LocalDateTime;

/**
 * 志愿者档案视图（管理端列表 / 详情共用；C 端「我的档案」用 {@link VolunteerMyProfile}）。
 *
 * <p>{@code level} 由 {@code attendanceCount} 派生（不落库）：
 * {@code NEW} 新志愿者 / {@code SENIOR} 老志愿者。
 *
 * <p>{@code quickLane} 仅在「通行证申证审核」场景有意义（老志愿者免审快速通道标记），
 * 由调用方按需填充；档案列表场景恒 false。
 */
public record VolunteerProfileView(
        Long id,
        Long userId,
        String userNo,
        String nickname,
        String realnameMask,
        Integer attendanceCount,
        Integer violationCount,
        Boolean exclusiveQualified,
        String level,
        String levelText,
        String status,
        String statusText,
        String blacklistReason,
        LocalDateTime blacklistedAt,
        LocalDateTime firstAttendanceTime,
        LocalDateTime lastAttendanceTime,
        String remark,
        LocalDateTime createdAt) {

    /** 等级常量（与实体一致，避免视图层反向依赖实体） */
    public static final String LEVEL_NEW = "NEW";
    public static final String LEVEL_SENIOR = "SENIOR";
}
