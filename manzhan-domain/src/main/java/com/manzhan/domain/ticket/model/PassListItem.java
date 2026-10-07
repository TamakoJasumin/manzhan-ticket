package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端通行证列表项（API-C-036 {@code list[]} 元素）。
 *
 * @param passId         通行证 id
 * @param passNo         通行证编号
 * @param passType       类型（<b>七值</b>，见 {@link com.manzhan.domain.ticket.entity.Pass}）
 * @param passTypeName   类型中文名
 * @param eventId        活动 id
 * @param eventTitle     活动标题
 * @param eventCoverUrl  活动封面
 * @param eventStartTime 活动开始时间
 * @param eventEndTime   活动结束时间
 * @param venue          场馆
 * @param realnameMask   持证人姓名脱敏
 * @param orgName        所属机构 / 社团
 * @param validStart     有效期开始
 * @param validEnd       有效期结束
 * @param verifyCount    累计核验次数
 * @param status         状态（<b>独立三值</b> UNUSED / EXPIRED / VOIDED）
 * @param statusText     状态中文名
 * @param exemptTicket   是否免门票（恒 true：七类一律免票，BR-PASS-009）
 * @param qrAvailable     当前是否可出示核验（有效期内且状态 UNUSED）
 * @param actions         可用操作（当前仅 VIEW_QR）
 * @param createdAt      发放时间
 */
public record PassListItem(
        Long passId,
        String passNo,
        String passType,
        String passTypeName,
        Long eventId,
        String eventTitle,
        String eventCoverUrl,
        java.time.LocalDateTime eventStartTime,
        java.time.LocalDateTime eventEndTime,
        String venue,
        String realnameMask,
        String orgName,
        LocalDateTime validStart,
        LocalDateTime validEnd,
        int verifyCount,
        String status,
        String statusText,
        boolean exemptTicket,
        boolean qrAvailable,
        List<String> actions,
        LocalDateTime createdAt) {
}