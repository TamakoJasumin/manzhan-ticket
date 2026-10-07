package com.manzhan.api.miniapp.dto.ticket;

/**
 * API-C-021 票券状态统计。
 *
 * <p><b>{@code usable} 与 {@code unused} 的差别</b>：{@code unused} 是状态为 UNUSED 的全部票，
 * 但其中处于<b>转让中</b>的票二维码被冻结、不可核销，故「可出示」要减去这部分。
 * 两者混用会让用户拿着转让中的票去排队核销然后被拒。
 *
 * @param all          全部票券
 * @param unused       待使用
 * @param used         已使用（次数已达上限）
 * @param expired      已失效
 * @param transferring 转让中
 * @param transferred  已转让
 * @param voided       已作废
 * @param usable       当前可出示核销
 */
public record TicketSummaryVo(
        long all,
        long unused,
        long used,
        long expired,
        long transferring,
        long transferred,
        long voided,
        long usable) {
}
