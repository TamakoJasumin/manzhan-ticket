package com.manzhan.domain.message.model;

/**
 * 留言举报结果（API-C-108）。
 *
 * @param messageId 被举报的留言 ID
 * @param reported  是否已登记（重复举报时仍为 true，表示「你的举报已在」而非「本次新登记」）
 */
public record MessageReportView(
        Long messageId,
        boolean reported) {
}
