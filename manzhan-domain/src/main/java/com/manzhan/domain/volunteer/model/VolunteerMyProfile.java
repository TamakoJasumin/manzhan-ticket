package com.manzhan.domain.volunteer.model;

/**
 * C 端「我的志愿者档案」视图（对标黑卡页身份卡）。
 *
 * <p>{@code exists = false} 表示尚无档案（未报名过志愿者招募），
 * C 端据此渲染「报名引导」空态；服务端<b>不自动建档</b>（避免脏档）。
 */
public record VolunteerMyProfile(
        Boolean exists,
        Long profileId,
        String realnameMask,
        Integer attendanceCount,
        String level,
        String levelText,
        Boolean exclusiveQualified,
        String status,
        String statusText) {
}
