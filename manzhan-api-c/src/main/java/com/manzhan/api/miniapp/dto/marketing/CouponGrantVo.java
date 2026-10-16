package com.manzhan.api.miniapp.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 我的优惠券（API-C-106）。
 *
 * @param grantId     发放记录 ID
 * @param couponId    优惠券模板 ID
 * @param couponName  券名
 * @param grantAmount 面额（<b>分</b>）
 * @param status      状态
 * @param statusText  状态中文名
 * @param grantTime   发放时间
 * @param usedTime    使用时间
 * @param usable      是否仍可使用（未使用且未过期）
 * @param minAmount   使用门槛（分，0 = 无门槛；2026-10-16 新增）
 * @param validEndTime 有效期结束（空 = 不限；2026-10-16 新增）
 */
public record CouponGrantVo(
        @Schema(description = "发放记录 ID") Long grantId,
        @Schema(description = "优惠券模板 ID") Long couponId,
        @Schema(description = "券名") String couponName,
        @Schema(description = "面额，单位分") Integer grantAmount,
        @Schema(description = "状态") String status,
        @Schema(description = "状态中文名") String statusText,
        @Schema(description = "发放时间") LocalDateTime grantTime,
        @Schema(description = "使用时间") LocalDateTime usedTime,
        @Schema(description = "是否仍可使用") boolean usable,
        @Schema(description = "使用门槛，单位分，0 = 无门槛") Integer minAmount,
        @Schema(description = "有效期结束，空 = 不限") LocalDateTime validEndTime) {
}
