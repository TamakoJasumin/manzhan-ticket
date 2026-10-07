package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端退款进度详情（API-C-035）。
 *
 * <p><b>刻意不返回</b> {@code wxRefundStatus} / {@code failReason} / {@code retryCount}：
 * 这些是内部排障字段，尤其 {@code failReason} 可能含微信原始报错，
 * 对外暴露既无用户价值又有泄露风险（契约附录 8.3 精神）。
 *
 * @param refund        列表项全部字段
 * @param reasonType    退款原因类型
 * @param reason        用户填写的原因
 * @param evidenceUrls  凭证图片 URL 数组
 * @param tickets       退款票券明细（含票券码与分摊退款额）
 * @param firstReviewTime   初审时间（契约 API-C-035）
 * @param firstReviewOpinion 初审意见
 * @param finalReviewTime   复核时间（契约 API-C-035）
 * @param finalReviewOpinion 复核意见
 * @param refundTime        退款成功时间
 * @param failReason    失败原因（仅 FAILED 非空；<b>内部排障字段，前端不直接展示</b>）
 * @param progressNodes 审批链路节点（供前端时间轴；status ∈ DONE / DOING / TODO / RETRY）
 */
public record RefundDetailView(
        RefundListItem refund,
        String reasonType,
        String reason,
        List<String> evidenceUrls,
        List<RefundTicketDetail> tickets,
        LocalDateTime firstReviewTime,
        String firstReviewOpinion,
        LocalDateTime finalReviewTime,
        String finalReviewOpinion,
        LocalDateTime refundTime,
        String failReason,
        List<RefundProgressNode> progressNodes) {
}