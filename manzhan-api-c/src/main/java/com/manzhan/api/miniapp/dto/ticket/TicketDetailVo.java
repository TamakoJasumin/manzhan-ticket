package com.manzhan.api.miniapp.dto.ticket;

import java.time.LocalDateTime;

/**
 * API-C-022 票券详情（<b>含核销二维码</b>）。
 *
 * <p><b>{@code qrToken} 不缓存</b>：管理端补发会让 {@code qr_version + 1}，
 * 缓存过的旧码会被核销端判为失效，表现为「补发了但还是扫不出来」。
 *
 * @param ticketId       票券 ID
 * @param ticketNo       票券码（手工输码兜底）
 * @param qrToken        二维码签名串（前端据此生成二维码图片）
 * @param qrVersion      二维码版本号
 * @param eventId        活动 ID
 * @param eventTitle     活动标题
 * @param eventStartTime 活动开始时间
 * @param eventEndTime   活动结束时间
 * @param venue          场馆
 * @param sessionId      场次 ID
 * @param sessionName    场次名称
 * @param ticketTypeName 票种名称
 * @param ticketCategory 票种类别
 * @param realnameMask   持票人姓名脱敏
 * @param status         票券状态
 * @param statusText     状态中文名
 * @param entryLimit     入场次数上限
 * @param usedCount      已入场次数
 * @param entryText      入场次数展示文案
 * @param qrAvailable    当前是否可出示核销
 * @param firstVerifyTime 首次核销时间
 * @param usedAt         最近一次入场时间
 * @param expireTime     失效时间
 * @param voidReason     作废原因（REFUND / ADMIN_VOID）
 * @param source         票券来源（PURCHASE / TRANSFER / COMPENSATE）
 * @param transferCount  已发起转让次数（上限 1）
 * @param transferId     进行中的转让单 ID
 * @param orderId        来源订单 ID
 * @param orderNo        来源订单号
 * @param createdAt      出票时间
 */
public record TicketDetailVo(
        Long ticketId,
        String ticketNo,
        String qrToken,
        int qrVersion,
        Long eventId,
        String eventTitle,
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
        LocalDateTime firstVerifyTime,
        LocalDateTime usedAt,
        LocalDateTime expireTime,
        String voidReason,
        String source,
        int transferCount,
        Long transferId,
        Long orderId,
        String orderNo,
        LocalDateTime createdAt) {
}
