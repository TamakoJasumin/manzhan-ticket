package com.manzhan.domain.marketing.error;

import com.manzhan.common.core.ErrorCode;

/**
 * C 端优惠券使用与抵扣错误码（号段 {@code 411xx}，2026-10-16 新增）。
 *
 * <p>与 docs/API-CONTRACTS.md（C 端篇） §3.10 逐条对齐；
 * 使用与回滚规则见 docs/BUSINESS-RULES.md §4.11 BR-COUPON-001~007。
 *
 * <p>口径说明：{@code 41101}「不存在或不可用」故意合并「不存在 / 归属他人 / 已作废 /
 * 未到生效时间」四种情形 —— 区分它们会把「猜券 ID」变成一个可探测的接口（枚举攻击面），
 * 且对正常用户而言这些情形的处置动作完全一致（回券页重新选）。
 */
public enum CMarketingErrorCode implements ErrorCode {

    /** 券不存在 / 归属他人 / 已作废 / 未到生效时间（合并口径，不泄露他人券信息） */
    COUPON_UNAVAILABLE(41101, "优惠券不存在或不可用"),

    /** 券已使用（含同券并发抢占失败） */
    COUPON_ALREADY_USED(41102, "该优惠券已被使用"),

    /** 券已过期 */
    COUPON_EXPIRED(41103, "该优惠券已过期"),

    /** 未达门槛，文案：订单金额未达到优惠券使用门槛（满 {0} 元可用） */
    COUPON_THRESHOLD_NOT_MET(41104, "订单金额未达到优惠券使用门槛（满 {0} 元可用）"),

    /** 券适用范围与订单明细无交集 */
    COUPON_SCOPE_NOT_MATCH(41105, "该优惠券不适用于当前活动或票种");

    private final int code;
    private final String message;
    private final int httpStatus;

    CMarketingErrorCode(int code, String message) {
        this(code, message, 200);
    }

    CMarketingErrorCode(int code, String message, int httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }

    @Override
    public int httpStatus() {
        return httpStatus;
    }
}
