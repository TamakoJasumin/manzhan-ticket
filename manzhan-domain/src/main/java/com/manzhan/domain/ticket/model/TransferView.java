package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端转让发起结果（API-C-040 {@code data}）。
 *
 * <p><b>{@code transferCode}</b> 是领取链接 token，用于分享卡片；领取人凭它换取转让详情。
 *
 * @param transferId   转让单 id
 * @param transferNo   转让单号
 * @param ticketId     票券 id
 * @param ticketNo     票券码
 * @param status       固定 PENDING
 * @param statusText   待领取
 * @param transferCode 领取码 / 分享 token
 * @param expireTime   领取截止时间（发起 + transfer.expire_hours = 24 小时）
 * @param initiateTime 发起时间
 */
public record TransferView(
        Long transferId,
        String transferNo,
        Long ticketId,
        String ticketNo,
        String status,
        String statusText,
        String transferCode,
        LocalDateTime expireTime,
        LocalDateTime initiateTime) {
}