package com.manzhan.api.admin.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * API-MKT-07 批量生成兑换码请求体。
 *
 * <p>码值由服务端安全随机生成（剔除易混淆字符），前端只决定批次名、数量与有效期。
 */
@Schema(description = "批量生成兑换码请求")
public record RedeemCodeGenerateRequest(

        @Schema(description = "批次名称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入批次名称")
        String batchName,

        @Schema(description = "关联优惠券模板 ID；为空表示仅兑换权益不发券")
        Long couponId,

        @Schema(description = "生成数量（1 ~ 10000）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请输入生成数量")
        Integer count,

        @Schema(description = "有效期开始（yyyy-MM-dd HH:mm:ss）")
        String validStartTime,

        @Schema(description = "有效期结束（yyyy-MM-dd HH:mm:ss）")
        String validEndTime,

        @Schema(description = "备注")
        String remark) {
}
