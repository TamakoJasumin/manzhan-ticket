package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** TT-06 库存调整请求体（reason 必填；INCREASE/DECREASE 为正整数，SET 为目标总库存）。 */
@Schema(description = "库存调整请求")
public record StockAdjustRequest(

        @Schema(description = "调整类型：INCREASE / DECREASE / SET", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择调整类型")
        String adjustType,

        @Schema(description = "变更量", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请输入变更量")
        Integer changeValue,

        @Schema(description = "调整原因（≤500，必填留痕）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入调整原因")
        String reason,

        @Schema(description = "票种乐观锁版本号（并发保护，建议必传）")
        Long version) {
}
