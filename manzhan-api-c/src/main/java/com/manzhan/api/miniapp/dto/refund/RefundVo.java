package com.manzhan.api.miniapp.dto.refund;

import java.time.LocalDateTime;

/**
 * API-C-034 退款进度列表项。
 *
 * <p><b>{@code statusText} 与 {@code progressNode} 是两套文案</b>（都是契约定的）：
 * 前者是状态名（「待初审」），后者是进度描述（「客服初审中」）。
 * 不要图省事只返回一个 —— 前端的时间轴与状态标签用法不同。
 *
 * @param refundApplyId 退款申请 ID
 * @param refundNo      退款单号
 * @param orderId       订单 ID
 * @param orderNo       订单号
 * @param eventTitle    活动标题
 * @param status        退款状态（FAILED 对外为「退款处理中」）
 * @param statusText    状态中文名
 * @param applyAmount   申请退款金额（分）
 * @param actualAmount  实际退款金额（分，可空）
 * @param reasonType    退款原因类型
 * @param reason        申请原因
 * @param ticketCount   退款票券数量
 * @param submitTime    提交时间
 * @param refundTime    退款成功时间
 * @param progressNode  进度节点文案
 */
public record RefundVo(
        Long refundApplyId,
        String refundNo,
        Long orderId,
        String orderNo,
        String eventTitle,
        String status,
        String statusText,
        long applyAmount,
        Long actualAmount,
        String reasonType,
        String reason,
        int ticketCount,
        LocalDateTime submitTime,
        LocalDateTime refundTime,
        String progressNode) {
}
