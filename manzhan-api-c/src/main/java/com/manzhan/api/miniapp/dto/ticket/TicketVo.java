package com.manzhan.api.miniapp.dto.ticket;

import java.time.LocalDateTime;

/**
 * API-C-020 票券列表项。
 *
 * @param ticketId      票券 ID
 * @param ticketNo      票券码
 * @param eventId       活动 ID
 * @param eventTitle    活动标题
 * @param eventCoverUrl 活动封面
 * @param sessionId     场次 ID
 * @param sessionName   场次名称
 * @param ticketTypeName 票种名称
 * @param realnameMask  持票人姓名脱敏
 * @param status        票券状态（六值）
 * @param statusText    状态中文名
 * @param entryLimit    入场次数上限
 * @param usedCount     已入场次数
 * @param entryText     入场次数展示文案
 * @param qrAvailable   当前是否可出示核销
 * @param expireTime    失效时间
 * @param payAmount     实付票价（分）
 * @param createdAt     出票时间
 */
public record TicketVo(
        Long ticketId,
        String ticketNo,
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        Long sessionId,
        String sessionName,
        String ticketTypeName,
        String realnameMask,
        String status,
        String statusText,
        int entryLimit,
        int usedCount,
        String entryText,
        boolean qrAvailable,
        LocalDateTime expireTime,
        long payAmount,
        LocalDateTime createdAt) {
}
