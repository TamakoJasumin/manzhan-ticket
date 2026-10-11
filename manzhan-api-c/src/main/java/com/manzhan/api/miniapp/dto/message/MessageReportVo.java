package com.manzhan.api.miniapp.dto.message;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 留言举报结果（API-C-108）。
 *
 * @param messageId 被举报的留言 ID
 * @param reported  举报是否已登记
 */
public record MessageReportVo(
        @Schema(description = "留言 ID") Long messageId,
        @Schema(description = "举报是否已登记（重复举报幂等返回 true）") boolean reported) {
}
