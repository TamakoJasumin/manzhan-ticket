package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端票券列表项（API-C-020 {@code list[]} 元素）。
 *
 * <p>{@code statusText} 由 {@code TicketQueryService#statusText} 统一产出，
 * 避免 C 端与管理端各写一份映射后文案漂移。
 *
 * @param ticketId       票券 id
 * @param ticketNo       票券码
 * @param eventId        活动 id
 * @param eventTitle     活动标题
 * @param eventCoverUrl  活动封面
 * @param eventStartTime 活动开始时间
 * @param eventEndTime   活动结束时间
 * @param venue          场馆
 * @param sessionId      场次 id
 * @param sessionName    场次名
 * @param ticketTypeName 票种名
 * @param ticketCategory 票种类别
 * @param realnameMask   持票人姓名脱敏
 * @param status         票券状态（六值）
 * @param statusText     状态中文名
 * @param entryLimit     入场次数上限
 * @param usedCount      已入场次数
 * @param entryText      入场次数展示文案（如「已入场 1/4 次」「可入场 1 次」）
 * @param qrAvailable    当前是否可出示核销
 * @param expireTime     失效时间
 * @param voidReason     作废原因（REFUND / ADMIN_VOID）
 * @param payAmount      实付票价（分；取所属订单明细小计 / 数量）
 * @param createdAt      出票时间
 */
public record TicketListItem(
        Long ticketId,
        String ticketNo,
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        LocalDateTime eventStartTime,
        LocalDateTime eventEndTime,
        String venue,
        Long sessionId,
        String sessionName,
        String ticketTypeName,
        String ticketCategory,
        String realnameMask,
        String status,
        String statusText,
        int entryLimit,
        int usedCount,
        String entryText,
        boolean qrAvailable,
        LocalDateTime expireTime,
        String voidReason,
        long payAmount,
        LocalDateTime createdAt) {
}