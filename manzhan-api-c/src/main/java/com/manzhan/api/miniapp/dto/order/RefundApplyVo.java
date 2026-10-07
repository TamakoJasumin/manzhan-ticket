package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;

/**
 * API-C-016 订单退款申请摘要。
 *
 * @param refundNo    退款单号
 * @param status      退款状态
 * @param statusText  状态中文名（FAILED 对外显示「退款处理中」）
 * @param applyAmount 申请退款金额（分）
 * @param submitTime  提交时间
 */
public record RefundApplyVo(
        String refundNo,
        String status,
        String statusText,
        long applyAmount,
        LocalDateTime submitTime) {
}
