package com.manzhan.api.miniapp.dto.refund;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-035 退款进度详情（<b>两级审批链路</b>，BR-REF-007）。
 *
 * @param refund            列表项全部字段
 * @param evidenceUrls      凭证图片 URL 数组
 * @param tickets           退款票券明细（含分摊退款额）
 * @param firstReviewTime   初审时间
 * @param firstReviewOpinion 初审意见
 * @param finalReviewTime   复核时间
 * @param finalReviewOpinion 复核意见
 * @param refundTime        退款成功时间
 * @param failReason        失败原因（<b>前端不直接展示</b>，仅排障用）
 * @param progressNodes     审批链路节点（status ∈ DONE / DOING / TODO / RETRY）
 */
public record RefundDetailVo(
        RefundVo refund,
        List<String> evidenceUrls,
        List<RefundTicketVo> tickets,
        LocalDateTime firstReviewTime,
        String firstReviewOpinion,
        LocalDateTime finalReviewTime,
        String finalReviewOpinion,
        LocalDateTime refundTime,
        String failReason,
        List<RefundProgressNodeVo> progressNodes) {

    /**
     * 退款票券明细。
     *
     * @param ticketId      票券 ID
     * @param ticketNo      票券码
     * @param ticketTypeName 票种名
     * @param sessionName   场次名
     * @param refundAmount  该票分摊的退款额（分）
     */
    public record RefundTicketVo(
            Long ticketId,
            String ticketNo,
            String ticketTypeName,
            String sessionName,
            long refundAmount) {
    }

    /**
     * 审批链路节点。
     *
     * @param nodeName 节点名
     * @param status   DONE / DOING / TODO / RETRY
     * @param time     发生时间
     * @param opinion  处理意见
     */
    public record RefundProgressNodeVo(
            String nodeName,
            String status,
            LocalDateTime time,
            String opinion) {
    }
}
