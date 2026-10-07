package com.manzhan.domain.order.model;

import java.time.LocalDateTime;

/**
 * 订单详情里的退款申请摘要（契约 API-C-016 {@code refundApplies[]}）。
 *
 * <p><b>不含审核意见</b>：退款进度与意见由 {@code API-C-035 退款详情} 承载，
 * 在订单列表里重复一遍会让详情页变长，且两处文案一旦不同步会出现
 * 「订单页说已通过、退款页说已驳回」的观感。
 *
 * @param refundNo    退款单号
 * @param status      退款状态
 * @param statusText  状态中文名（FAILED 对外显示「退款处理中」）
 * @param applyAmount 申请退款金额（分）
 * @param submitTime  提交时间
 */
public record RefundApplySummary(
        String refundNo,
        String status,
        String statusText,
        long applyAmount,
        LocalDateTime submitTime) {
}
