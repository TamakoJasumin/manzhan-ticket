package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端退款进度列表项（API-C-034 {@code list[]} 元素）。
 *
 * <p>{@code statusText} 对 {@code FAILED} 恒显示「退款处理中，请稍后关注」，
 * <b>不向用户暴露「失败」字样</b>（§10.2 D-03 已裁决）——
 * 对外文案统一在 {@code RefundApplyService#statusText} 一处产出。
 *
 * @param refundApplyId 退款申请 id
 * @param refundNo      退款单号
 * @param orderId       订单 id
 * @param orderNo       订单号
 * @param eventId       活动 id
 * @param eventTitle    活动标题
 * @param applyAmount   申请退款金额（分）
 * @param actualAmount  实际退款金额（分；复核后确定，未定时为 null）
 * @param ticketCount   申请退款票数
 * @param status        退款状态
 * @param statusText    状态中文名（对外口径）
 * @param reasonType    退款原因类型
 * @param reason        申请原因（用户填写）
 * @param submitTime    提交时间
 * @param refundTime    退款成功时间
 * @param progressNode  进度节点文案（客服初审中 / 财务复核中 / 退款处理中 / 退款成功 / 已驳回）
 * @param firstOpinion  初审意见（可见）
 * @param finalOpinion  复核意见（可见）
 */
public record RefundListItem(
        Long refundApplyId,
        String refundNo,
        Long orderId,
        String orderNo,
        Long eventId,
        String eventTitle,
        long applyAmount,
        Long actualAmount,
        int ticketCount,
        String status,
        String statusText,
        String reasonType,
        String reason,
        LocalDateTime submitTime,
        LocalDateTime refundTime,
        String progressNode,
        String firstOpinion,
        String finalOpinion) {
}