package com.manzhan.domain.ticket.model;

import java.time.LocalDateTime;

/**
 * C 端转让领取结果（API-C-042 {@code data}）。
 *
 * <p><b>★ 一票一码唯一归属（BR-MSG-012）</b>：领取成功后
 * <b>原票券 {@code status → TRANSFERRED}（旧码立即失效）</b>，
 * 同时<b>新建</b>一张 {@code UNUSED} 票券（新 {@code ticket_no} + 新 HMAC 二维码）归属领取人。
 * 全站同一时刻仅有 1 个有效码。
 *
 * <p><b>★ {@code transfer.take_limit = 占用}（§10.1 第 23 项）</b>：
 * 领取人<b>占用</b>其限购额度 —— 新票的 {@code dedup_key} 生成列自然参与
 * {@code uk_ticket_identity}，与「该实名 + 同场次 + 同票种类别最多一张有效票」的约束一致，
 * 无需额外计数逻辑（防借道突破限购）。
 *
 * @param transferId     转让单 id
 * @param status         固定 CLAIMED
 * @param statusText     已领取
 * @param newTicketId    新生成的票券 id（归属领取人）
 * @param newTicketNo    新票券码
 * @param ticketTypeName 票种名称
 * @param sessionName    场次名称
 * @param entryLimit     入场次数上限（继承原值）
 * @param usedCount      已入场次数（继承原值）
 * @param claimTime      领取时间
 * @param validUntil     票券有效期（expire_time）
 */
public record TransferClaimView(
        Long transferId,
        String status,
        String statusText,
        Long newTicketId,
        String newTicketNo,
        String ticketTypeName,
        String sessionName,
        int entryLimit,
        int usedCount,
        LocalDateTime claimTime,
        LocalDateTime validUntil) {
}