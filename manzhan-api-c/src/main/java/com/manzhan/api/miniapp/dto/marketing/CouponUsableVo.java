package com.manzhan.api.miniapp.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * API-C-118 优惠券可用性试算结果（{@code list[]} 元素）。
 *
 * <p>可用券在前、不可用券在后，各自按发放时间倒序 —— 前端按数组顺序渲染即可，
 * 不必自己分组排序（分组规则一旦前端各写一份就会漂移）。
 *
 * @param grantId        券发放记录 ID
 * @param couponName     券名
 * @param grantAmount    面额（分；折扣券为「最高可减」）
 * @param minAmount      使用门槛（分，0 = 无门槛）
 * @param validEndTime   有效期结束（空 = 不限）
 * @param usable         本单是否可用
 * @param discountAmount 本单实际抵扣（分）；不可用时为 0
 * @param reasonCode     不可用原因码（41101~41105）；可用时为 null
 * @param reasonText     不可用原因文案（可直接展示）；可用时为 null
 */
public record CouponUsableVo(
        @Schema(description = "发放记录 ID") Long grantId,
        @Schema(description = "券名") String couponName,
        @Schema(description = "面额，单位分") Integer grantAmount,
        @Schema(description = "使用门槛，单位分，0 = 无门槛") Integer minAmount,
        @Schema(description = "有效期结束，空 = 不限") LocalDateTime validEndTime,
        @Schema(description = "本单是否可用") boolean usable,
        @Schema(description = "本单实际抵扣，单位分") long discountAmount,
        @Schema(description = "不可用原因码") Integer reasonCode,
        @Schema(description = "不可用原因文案") String reasonText) {
}
