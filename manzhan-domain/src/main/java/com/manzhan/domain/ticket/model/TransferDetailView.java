package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端转让详情（API-C-041，领取页）。
 *
 * <p><b>{@code claimable}</b> 由服务端计算并返回，前端不自行判断 ——
 * 涉及「是否本人发起 / 是否已实名 / 是否过期 / 是否已被领取」四个维度，
 * 前端本地判断必然与后端规则漂移。
 *
 * <p><b>{@code ticketNo} 对非发起人做脱敏</b>：防止通过转让页探测票券码
 * （票券码是手工输码核销的兜底凭证，泄露等于泄露核销能力）。
 *
 * @param transferId    转让单 id
 * @param transferNo    转让单号
 * @param bizType       固定 TICKET（<b>仅票券</b>；通行证不可转让，BR-PASS-010）
 * @param ticketId      票券 id
 * @param ticketNo      票券码（非发起人已脱敏）
 * @param eventId       活动 id
 * @param eventTitle    活动标题
 * @param coverUrl      活动封面
 * @param sessionName   场次名称
 * @param ticketTypeName 票种名称
 * @param fromUserName  发起人昵称（脱敏）
 * @param status        状态（PENDING / CLAIMED / CANCELLED / EXPIRED）
 * @param statusText    状态中文名
 * @param expireTime    领取截止时间
 * @param claimTime     领取时间
 * @param claimable     当前用户是否可领取
 * @param isSelf        是否为当前用户发起的转让
 * @param initiateTime  发起时间
 */
public record TransferDetailView(
        Long transferId,
        String transferNo,
        String bizType,
        Long ticketId,
        String ticketNo,
        Long eventId,
        String eventTitle,
        String coverUrl,
        String sessionName,
        String ticketTypeName,
        String fromUserName,
        String status,
        String statusText,
        LocalDateTime expireTime,
        LocalDateTime claimTime,
        boolean claimable,
        boolean isSelf,
        LocalDateTime initiateTime) {
}