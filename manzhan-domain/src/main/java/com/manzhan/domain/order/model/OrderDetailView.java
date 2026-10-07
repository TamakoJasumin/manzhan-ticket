package com.manzhan.domain.order.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端订单详情（API-C-016）。
 *
 * @param order          订单列表项的全部字段（前端无需二次请求）
 * @param discounted     是否已优惠（本期恒 false，保留字段以对齐契约金额构成）
 * @param contactName    联系人
 * @param contactPhoneMask 联系人手机（<b>脱敏</b>，不返回明文）
 * @param userRemark     用户备注
 * @param closeReason    关闭原因（status = CLOSED 时非空）
 * @param closeTime      关闭时间
 * @param finishTime     完成时间
 * @param items          明细列表
 * @param tickets        该订单下的票券 id（前端可据此跳转到票券页）
 */
public record OrderDetailView(
        OrderListItem order,
        LocalDateTime eventStartTime,
        LocalDateTime eventEndTime,
        String venue,
        boolean discounted,
        String payType,
        String contactName,
        String contactPhoneMask,
        String userRemark,
        String closeReason,
        LocalDateTime closeTime,
        LocalDateTime finishTime,
        List<OrderItemView> items,
        List<OrderTicketSummary> tickets,
        List<RefundApplySummary> refundApplies,
        List<OrderAction> actions) {
}