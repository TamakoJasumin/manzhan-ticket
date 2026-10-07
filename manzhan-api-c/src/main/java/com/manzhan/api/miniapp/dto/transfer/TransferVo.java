package com.manzhan.api.miniapp.dto.transfer;

import java.time.LocalDateTime;

/**
 * API-C-040 发起转让结果。
 *
 * <p><b>{@code transferCode} 是分享凭证</b>：前端把它拼进小程序分享卡片，
 * 领取人扫码进入 {@code API-C-041} 详情页。故它在成功响应里<b>必须下发</b>。
 *
 * @param transferId   转让单 ID
 * @param transferNo   转让单号
 * @param ticketId     票券 ID
 * @param ticketNo     票券码
 * @param status       固定 PENDING
 * @param statusText   待领取
 * @param transferCode 领取码 / 分享 token
 * @param expireTime   领取截止时间（发起 + 24 小时）
 * @param initiateTime 发起时间
 */
public record TransferVo(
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
