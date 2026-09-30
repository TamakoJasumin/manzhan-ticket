package com.manzhan.api.admin.dto.system;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** API-SYS-04 启用/停用管理员请求体。 */
@Schema(description = "启用/停用管理员请求")
public record AdminStatusRequest(

        @Schema(description = "目标状态：ENABLED / DISABLED", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "缺少目标状态")
        @Pattern(regexp = "^(ENABLED|DISABLED)$", message = "状态仅支持 ENABLED / DISABLED")
        String status,

        @Schema(description = "停用原因（停用时建议填写）")
        String reason) {
}
