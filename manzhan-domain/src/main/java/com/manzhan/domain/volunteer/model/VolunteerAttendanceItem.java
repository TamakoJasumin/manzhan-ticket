package com.manzhan.domain.volunteer.model;

import java.time.LocalDateTime;

/**
 * 志愿者有效出勤流水视图（管理端档案详情 / C 端档案页出勤记录共用）。
 */
public record VolunteerAttendanceItem(
        Long id,
        Long signupRecordId,
        Long eventId,
        String eventTitle,
        Long signupItemId,
        String itemName,
        LocalDateTime attendedAt,
        String source,
        String sourceText) {
}
