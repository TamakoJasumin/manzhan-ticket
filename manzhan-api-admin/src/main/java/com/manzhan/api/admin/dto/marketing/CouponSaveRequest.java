package com.manzhan.api.admin.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * API-MKT-02 新增 / 编辑优惠券模板请求体（带 {@code id} 即编辑）。
 *
 * <p>金额单位一律「分」；折扣券的 {@code discountRate} 用「折 ×10」整数（85 = 8.5 折）。
 * 时间字段按契约 §5.0 传 {@code yyyy-MM-dd HH:mm:ss} 字符串，由控制器统一解析。
 */
@Schema(description = "新增/编辑优惠券模板请求")
public record CouponSaveRequest(

        @Schema(description = "券 ID；为空表示新增，非空表示编辑")
        Long id,

        @Schema(description = "券名称", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请输入券名称")
        String couponName,

        @Schema(description = "券类型：FULL_REDUCTION 满减 / DISCOUNT 折扣 / CASH 无门槛现金券",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请选择券类型")
        String couponType,

        @Schema(description = "满减/现金券优惠金额（分）；折扣券不传")
        Integer discountAmount,

        @Schema(description = "折扣券折扣率（折 ×10，如 85 = 8.5 折）；满减/现金券不传")
        Integer discountRate,

        @Schema(description = "使用门槛金额（分），0 = 无门槛")
        Integer minAmount,

        @Schema(description = "折扣券最高优惠金额（分）")
        Integer maxDiscount,

        @Schema(description = "计划发放总量，0 = 不限量")
        Integer totalCount,

        @Schema(description = "每人限领张数，默认 1")
        Integer perLimit,

        @Schema(description = "适用范围：ALL 全场 / EVENT 指定活动 / TICKET_TYPE 指定票种")
        String scopeType,

        @Schema(description = "适用范围 ID 列表（逗号分隔）")
        String scopeIds,

        @Schema(description = "有效期开始（yyyy-MM-dd HH:mm:ss）")
        String validStartTime,

        @Schema(description = "有效期结束（yyyy-MM-dd HH:mm:ss）")
        String validEndTime,

        @Schema(description = "备注")
        String remark,

        @Schema(description = "乐观锁版本号（编辑时必传）")
        Long version) {
}
