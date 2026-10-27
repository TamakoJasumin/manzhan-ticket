package com.manzhan.domain.report.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * RPT-08 退款报表（ADM-M03）。
 *
 * <p><b>两套口径并存，字段名已区分，勿混用</b>：
 * <ul>
 *   <li><b>申请口径</b>{@code applyCount} / {@code pendingCount} / {@code reasonDistribution}：
 *       按 {@code created_at}（申请时间）归集，覆盖所有状态</li>
 *   <li><b>成功口径</b>{@code refundCount} / {@code refundAmount}：按 {@code refund_time}
 *       （退款完成时间）归集，仅 {@code status = REFUNDED}；金额取 {@code actual_amount}，
 *       为空时退化为 {@code apply_amount}（与 {@code ReportService#salesDaily} 一致）</li>
 * </ul>
 *
 * <p>⚠️ 两条时间轴不同是<b>刻意的</b>：「本月退款额」指本月**退出去**的钱（按完成日），
 * 不是「本月申请的退款里已完成的部分」。所以一条行的 {@code applyCount} 与
 * {@code refundCount} 不构成同一批单，不能相互求比率。
 *
 * <p><b>处理时效</b>{@code avgHandleHours}：从「申请」到「终审完成」的平均耗时，
 * 即 {@code final_review_time - created_at}，单位<b>小时</b>，保留 1 位小数；
 * 只统计已有终审时间的记录，无终审记录的不计入平均（避免把未审单算成 0 小时）。
 *
 * <p><b>原因分布</b>{@code reasonDistribution}：按 {@code reason_type} 分组，
 * 笔数用<b>申请口径</b>、金额用<b>申请金额</b>（{@code apply_amount}），
 * 与 {@code refundAmount} 的成功口径不同，已在字段名上区分（{@code applyAmount}）。
 *
 * @param applyCount         申请笔数（全部状态）
 * @param pendingCount       积压量：区间内申请、至今未到终态（REFUNDED / REJECTED）的笔数
 * @param refundCount        成功退款笔数
 * @param refundAmount       成功退款金额（分）
 * @param refundAmountYuan   成功退款金额（元，2 位小数）
 * @param avgHandleHours     平均处理时效（小时，1 位小数）
 * @param reasonDistribution 退款原因分布
 * @param list               按时间聚合的明细
 */
public record RefundReportVo(long applyCount,
                             long pendingCount,
                             long refundCount,
                             Long refundAmount,
                             BigDecimal refundAmountYuan,
                             BigDecimal avgHandleHours,
                             List<ReasonItem> reasonDistribution,
                             List<RefundRow> list) {

    /** 按时间（默认按日，{@code granularity=MONTH} 时按月）聚合的行。 */
    public record RefundRow(String date,
                            long applyCount,
                            long refundCount,
                            Long refundAmount,
                            BigDecimal refundAmountYuan,
                            BigDecimal avgHandleHours) {
    }

    /** 退款原因分布项（笔数与金额均为申请口径）。 */
    public record ReasonItem(String reasonType,
                             long count,
                             Long applyAmount,
                             BigDecimal applyAmountYuan,
                             BigDecimal ratio) {
    }
}
