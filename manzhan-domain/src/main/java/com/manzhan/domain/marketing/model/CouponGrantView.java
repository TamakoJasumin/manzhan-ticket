package com.manzhan.domain.marketing.model;

import java.time.LocalDateTime;

/**
 * 我的优惠券列表项（API-C-106）。
 *
 * <p><b>金额一律整数分</b>（{@code grantAmount} / {@code minAmount}），展示层才换算为元 ——
 * 与订单、票价保持同一口径，避免浮点误差与「分/元」混用。
 *
 * @param grantId      发放记录 ID
 * @param couponId     优惠券模板 ID
 * @param couponName   券名
 * @param grantAmount  券面额（分）
 * @param status       状态（UNUSED / USED / VOIDED / EXPIRED）
 * @param statusText   状态中文名
 * @param grantTime    发放时间
 * @param usedTime     使用时间（未使用为 null）
 * @param minAmount    使用门槛（分，0 = 无门槛；模板缺失为 null）
 * @param validEndTime 有效期结束（空 = 不限；模板缺失为 null）
 */
public record CouponGrantView(
        Long grantId,
        Long couponId,
        String couponName,
        Integer grantAmount,
        String status,
        String statusText,
        LocalDateTime grantTime,
        LocalDateTime usedTime,
        Integer minAmount,
        LocalDateTime validEndTime) {

    /** 是否仍可使用（未使用且未过期；2026-10-16 起含有效期判定）。 */
    public boolean usable() {
        if (!"UNUSED".equals(status)) {
            return false;
        }
        return validEndTime == null || !LocalDateTime.now().isAfter(validEndTime);
    }
}
