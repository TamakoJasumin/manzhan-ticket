package com.manzhan.domain.marketing.model;

import java.time.LocalDateTime;

/**
 * 我的优惠券列表项（API-C-106）。
 *
 * <p><b>金额一律整数分</b>（{@code grantAmount}），展示层才换算为元 ——
 * 与订单、票价保持同一口径，避免浮点误差与「分/元」混用。
 *
 * @param grantId     发放记录 ID
 * @param couponId    优惠券模板 ID
 * @param couponName  券名
 * @param grantAmount 券面额（分）
 * @param status      状态（UNUSED / USED / VOIDED / EXPIRED）
 * @param statusText  状态中文名
 * @param grantTime   发放时间
 * @param usedTime    使用时间（未使用为 null）
 */
public record CouponGrantView(
        Long grantId,
        Long couponId,
        String couponName,
        Integer grantAmount,
        String status,
        String statusText,
        LocalDateTime grantTime,
        LocalDateTime usedTime) {

    /** 是否仍可使用。 */
    public boolean usable() {
        return "UNUSED".equals(status);
    }
}
