package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * 单张优惠券在「当前订单」下的可用性与抵扣试算结果（API-C-118）。
 *
 * <p><b>为什么「不可用」也要返回而不是直接报错</b>：选券面板要同时展示
 * 「可用」与「不可用（附原因）」两组。若接口对不可用券直接抛业务异常，
 * 前端就得为每张券捕获一次错误、还拿不到统一的数据形状 —— 那是把
 * 展示层逻辑硬塞进错误通道。这里改为「逐张返回结论」，异常只用于真故障。
 *
 * <p><b>金额一律整数分</b>（{@code grantAmount} / {@code minAmount} / {@code discountAmount}），
 * 展示层换算，与订单、票价同一口径。
 *
 * @param grantId        券发放记录 ID
 * @param couponName     券名（发放时的快照，模板改名不影响历史券）
 * @param grantAmount    券面额（分）；折扣券的面额是「最高可减」
 * @param minAmount      使用门槛（分，0 = 无门槛）
 * @param validEndTime   有效期结束（空 = 不限）
 * @param usable         本单是否可用
 * @param discountAmount 本单实际抵扣（分）；不可用时为 0
 * @param reasonCode     不可用原因的错误码（41101~41105）；可用时为 null
 * @param reasonText     不可用原因的可直接展示文案；可用时为 null
 */
public record CouponUsableView(
        Long grantId,
        String couponName,
        Integer grantAmount,
        Integer minAmount,
        LocalDateTime validEndTime,
        boolean usable,
        long discountAmount,
        Integer reasonCode,
        String reasonText) {
}
