package com.manzhan.domain.ticket.model;

/**
 * C 端票券状态统计（API-C-021）。
 *
 * <p>六个计数与 {@code ticket.status} 六值一一对应。
 *
 * <p><b>{@code usable} 的口径</b> = {@code valid - transferring}：
 * 「可出示核销」的票必须扣除转让中的（转让中票的二维码被冻结，不可核销）。
 *
 * @param all          全部票券
 * @param unused       待使用
 * @param used         已使用（核销次数已达上限）
 * @param expired      已失效
 * @param transferring 转让中
 * @param transferred  已转让
 * @param voided       已作废
 * @param usable       当前可出示核销（UNUSED 且不在转让中）
 */
public record TicketSummaryView(
        long all,
        long unused,
        long used,
        long expired,
        long transferring,
        long transferred,
        long voided,
        long usable) {
}