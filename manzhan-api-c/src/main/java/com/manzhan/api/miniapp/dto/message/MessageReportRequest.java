package com.manzhan.api.miniapp.dto.message;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 留言举报请求（API-C-108）。
 *
 * <p>{@code reason} 可空：前端可只点「举报」按钮不填理由。
 * 理由不是举报成立的前提，强制填写会让嫌麻烦的用户干脆不举报。
 *
 * @param reason 举报理由（≤200 字）
 */
public record MessageReportRequest(
        @Size(max = 200, message = "举报理由不得超过 200 字")
        @Schema(description = "举报理由，可空", example = "疑似黄牛倒票")
        String reason) {
}
