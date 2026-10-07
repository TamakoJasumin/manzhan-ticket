package com.manzhan.api.miniapp.dto.order;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-016 订单详情。
 *
 * @param orderId          订单 ID
 * @param orderNo          订单号
 * @param status           订单状态
 * @param statusText       状态中文名
 * @param eventId          活动 ID
 * @param eventTitle       活动标题
 * @param eventStartTime   活动开始时间
 * @param eventEndTime     活动结束时间
 * @param venue            场馆
 * @param totalAmount      订单总额（分）
 * @param discountAmount   优惠金额（分）
 * @param payAmount        应付金额（分）
 * @param paidAmount       实付金额（分）
 * @param refundedAmount   累计已退金额（分）
 * @param itemCount        票券总数量
 * @param ticketCount      已出票数量
 * @param createdAt        下单时间
 * @param payTime          支付时间（可空）
 * @param expireTime       支付截止时间
 * @param closeTime        关闭时间（可空）
 * @param closeReason      关闭原因（可空）
 * @param contactName      联系人（可空）
 * @param contactPhoneMask 联系人手机（脱敏）
 * @param userRemark       用户备注
 * @param payType          支付方式（WXPAY）
 * @param items            明细
 * @param tickets          票券摘要（不含二维码）
 * @param refundApplies    退款申请摘要
 * @param actions          可用操作：PAY / CANCEL / REFUND
 */
public record OrderDetailVo(
        Long orderId,
        String orderNo,
        String status,
        String statusText,
        Long eventId,
        String eventTitle,
        LocalDateTime eventStartTime,
        LocalDateTime eventEndTime,
        String venue,
        long totalAmount,
        long discountAmount,
        long payAmount,
        long paidAmount,
        long refundedAmount,
        int itemCount,
        int ticketCount,
        LocalDateTime createdAt,
        LocalDateTime payTime,
        LocalDateTime expireTime,
        LocalDateTime closeTime,
        String closeReason,
        String contactName,
        String contactPhoneMask,
        String userRemark,
        String payType,
        List<OrderItemVo> items,
        List<OrderTicketVo> tickets,
        List<RefundApplyVo> refundApplies,
        List<String> actions) {
}
