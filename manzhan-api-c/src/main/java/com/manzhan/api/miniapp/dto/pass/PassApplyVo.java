package com.manzhan.api.miniapp.dto.pass;

import java.time.LocalDateTime;

/**
 * API-C-038 提交结果 / API-C-039 列表项（契约两处字段一致）。
 *
 * @param passApplyId     申请单 ID
 * @param applyNo         申请单号
 * @param passType        申请类型（仅两值）
 * @param passTypeName    类型中文名
 * @param eventId         活动 ID
 * @param eventTitle      活动标题
 * @param auditStatus     审核状态（PENDING / APPROVED / RETURNED / REJECTED）
 * @param auditStatusText 审核状态中文名
 * @param auditOpinion    审核意见（退回 / 未通过时非空）
 * @param returnCount     退回重提次数
 * @param canResubmit     是否可重新提交（RETURNED 且未超次数）
 * @param passId          审核通过后生成的通行证 ID
 * @param auditTime       审核时间
 * @param submitTime      提交时间
 */
public record PassApplyVo(
        Long passApplyId,
        String applyNo,
        String passType,
        String passTypeName,
        Long eventId,
        String eventTitle,
        String auditStatus,
        String auditStatusText,
        String auditOpinion,
        int returnCount,
        boolean canResubmit,
        Long passId,
        LocalDateTime auditTime,
        LocalDateTime submitTime) {
}
