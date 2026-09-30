package com.manzhan.api.admin.dto.order;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/** REF-03/04 审批请求体（初审/复核共用；通过时可定实际退款金额）。 */
@Schema(description = "退款审批请求")
public record RefundReviewRequest(

        @Schema(description = "是否通过", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "缺少审批结论")
        Boolean approved,

        @Schema(description = "审批意见（驳回时必填）")
        String opinion,

        @Schema(description = "实际退款金额（元，通过时可选；空 = 按申请金额全额退）")
        BigDecimal actualAmountYuan) {
}
