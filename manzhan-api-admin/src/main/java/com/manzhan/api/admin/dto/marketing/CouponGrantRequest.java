package com.manzhan.api.admin.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * API-MKT-04 定向 / 批量发放优惠券请求体。
 *
 * <p>单人为定向发放（TARGETED），多人为批量发放（BATCH，可指定 {@code batchNo}）。
 * 发放幂等：同一券 + 同一用户重复提交只会被跳过，不会重复发券。
 */
@Schema(description = "定向/批量发放优惠券请求")
public record CouponGrantRequest(

        @Schema(description = "优惠券模板 ID", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请选择要发放的优惠券")
        Long couponId,

        @Schema(description = "目标用户 ID 列表（1 人 = 定向，多人 = 批量）",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "请至少选择一位发放用户")
        List<Long> userIds,

        @Schema(description = "批量发放批次号；为空时按时间自动生成")
        String batchNo,

        @Schema(description = "发放备注（记录活动/用途）")
        String remark) {
}
