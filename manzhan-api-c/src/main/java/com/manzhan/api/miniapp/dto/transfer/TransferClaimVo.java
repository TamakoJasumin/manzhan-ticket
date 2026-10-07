package com.manzhan.api.miniapp.dto.transfer;

import java.time.LocalDateTime;

/**
 * API-C-042 领取转让结果。
 *
 * <p><b>★ 一票一码唯一归属（BR-MSG-012）</b>：领取成功后原票券置
 * {@code TRANSFERRED}（旧码立即失效），并<b>新建</b>一张归属领取人的票券
 * （新票号 + 新二维码）。故这里返回的是 {@code newTicketId} 而非原票券 ID。
 *
 * @param transferId     转让单 ID
 * @param status         固定 CLAIMED
 * @param statusText     已领取
 * @param newTicketId    新生成的票券 ID（归属领取人）
 * @param newTicketNo    新票券码
 * @param ticketTypeName 票种名称
 * @param sessionName    场次名称
 * @param entryLimit     入场次数上限（继承原值）
 * @param usedCount      已入场次数（继承原值）
 * @param claimTime      领取时间
 * @param validUntil     票券有效期
 */
public record TransferClaimVo(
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
