package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-014 订单列表项。
 *
 * <p><b>{@code actions} 由服务端下发</b>：可用操作是「状态 × 支付时限 × 是否已出票」的
 * 组合结果，让前端按 {@code status} 自行推断会在「超时未关单」时给出必然失败的按钮。
 *
 * @param orderId         订单 ID
 * @param orderNo         订单号
 * @param eventId         活动 ID
 * @param eventTitle      活动标题
 * @param coverUrl        活动封面
 * @param status          订单状态
 * @param statusText      状态中文名（前端兜底，建议以本地字典为准）
 * @param itemCount       票券总数量
 * @param payAmount       应付金额（分）
 * @param paidAmount      实付金额（分）
 * @param refundedAmount  累计已退金额（分）
 * @param createdAt       下单时间
 * @param payTime         支付时间（可空）
 * @param expireTime      支付截止时间
 * @param itemSummary     明细摘要（票种名 + 场次名 + 数量）
 * @param actions         可用操作：PAY / CANCEL / REFUND / VIEW_TICKET
 */
public record OrderListVo(
        Long orderId,
        String orderNo,
        Long eventId,
        String eventTitle,
        String coverUrl,
        String status,
        String statusText,
        int itemCount,
        long payAmount,
        long paidAmount,
        long refundedAmount,
        LocalDateTime createdAt,
        LocalDateTime payTime,
        LocalDateTime expireTime,
        List<OrderItemSummaryVo> itemSummary,
        List<String> actions) {
}
