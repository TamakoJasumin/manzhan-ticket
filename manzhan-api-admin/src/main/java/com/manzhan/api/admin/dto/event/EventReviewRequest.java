package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * EVT-13 活动审核请求体（ADM-C07）。
 *
 * <p>审核通过后活动直接进入 {@code ON_SALE}（沿用 EVT-06 的上架规则：至少 1 个启用场次 + 1 个票种）；
 * 驳回则退回 {@code DRAFT}，且 {@code opinion} 必填（错误码 41025）。
 */
@Schema(description = "活动审核请求")
public record EventReviewRequest(

        @Schema(description = "审核结果：true = 通过并上架 / false = 驳回并退回草稿",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请选择审核结果")
        Boolean approved,

        @Schema(description = "审核意见（驳回时必填，≤500 字）")
        @Size(max = 500, message = "审核意见不超过 500 字")
        String opinion) {
}
