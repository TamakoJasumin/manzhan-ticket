package com.manzhan.api.admin.dto.order;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** ORD-03 关闭订单请求体。 */
@Schema(description = "关闭订单请求")
public record OrderCloseRequest(

        @Schema(description = "关单原因（必填留痕）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入关单原因")
        String reason) {
}
