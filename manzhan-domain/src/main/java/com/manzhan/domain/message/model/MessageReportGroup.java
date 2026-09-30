package com.manzhan.domain.message.model;

import java.time.LocalDateTime;

/**
 * MSG-07 举报列表的一行 =「某个留言 + 它被举报的聚合信息」（ADM-I04）。
 *
 * <p><b>为什么不是直接返回 message_report 行</b>：契约要求「按举报量排序」，
 * 即列表的主体是<b>被举报的留言</b>而不是单条举报记录。
 * 因此这里按 {@code message_id} 聚合并带出留言内容预览，
 * 前端点开该行再逐条 Review 明细（明细未在 P1 契约内，本期不提供）。
 *
 * @param messageId        被举报留言 message.id
 * @param contentPreview   留言内容预览（超过 100 字截断，避免大字段刷屏）
 * @param messageStatus    留言当前状态：PENDING / VISIBLE / HIDDEN / DELETED
 * @param eventId          所属活动（来自 message.event_id）
 * @param reportCount      符合当前筛选条件的举报条数（用于排序）
 * @param pendingCount     该留言仍未处置的举报条数（PENDING，用于红点）
 * @param firstReportTime  最早举报时间
 * @param lastReportTime   最近举报时间
 * @param latestReportId   最近一条举报记录的 id（便于直接处置）
 * @param latestReportStatus 最近一条举报记录的状态
 * @param latestReasonType 最近一条举报的原因类型
 * @param latestReason     最近一条举报的补充说明
 */
public record MessageReportGroup(
        Long messageId,
        String contentPreview,
        String messageStatus,
        Long eventId,
        int reportCount,
        int pendingCount,
        LocalDateTime firstReportTime,
        LocalDateTime lastReportTime,
        Long latestReportId,
        String latestReportStatus,
        String latestReasonType,
        String latestReason) {
}
