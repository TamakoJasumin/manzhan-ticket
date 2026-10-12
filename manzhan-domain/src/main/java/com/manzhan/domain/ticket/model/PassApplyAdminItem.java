package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * 管理端「通行证申证审核」列表 / 详情行（V2 新增，BR-VOL-006 / BR-PASS-005）。
 *
 * <p><b>quickLane（老志愿者快速通道标记）实时计算、不落库</b>：
 * 仅 {@code passType = VOLUNTEER} 且申请人档案 {@code attendance_count >= 阈值} 时为 true。
 * 档案等级随出勤变化，落快照必然过期，故每次查询现算。
 */
public record PassApplyAdminItem(
        Long id,
        String applyNo,
        Long userId,
        String userNo,
        String nickname,
        String passType,
        String passTypeText,
        Long eventId,
        String eventTitle,
        String realnameMask,
        String contactPhoneMask,
        String orgName,
        String auditStatus,
        String auditStatusText,
        String auditOpinion,
        String auditorName,
        LocalDateTime auditTime,
        Integer returnCount,
        Long passId,
        Boolean quickLane,
        LocalDateTime createdAt) {
}
