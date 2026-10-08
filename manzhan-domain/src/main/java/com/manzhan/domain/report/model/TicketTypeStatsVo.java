package com.manzhan.domain.report.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * TT-11 单票种销售统计（ADM-D07）。
 *
 * <p><b>口径</b>（与 {@code ReportService} 的报表口径同源）：
 * <ul>
 *   <li>销量 / 销售额 / 订单数取「已支付订单的 {@code order_item}」
 *       （状态集 {@code PAID/REFUND_APPLYING/REFUNDED/COMPLETED}，按 {@code order.pay_time} 归集）；</li>
 *   <li>出票量 {@code issuedCount} = 该票种 {@code ticket} 中「非 VOIDED 且非 COMPENSATE」
 *       的条数（补发票不计入售出）；作废数 {@code voidedCount} = 状态为 VOIDED 的条数；</li>
 *   <li>核销 {@code usedCount} = {@code verify_record}（{@code is_revoked=0}）<b>去重</b>票券数；
 *       {@code entryCount} = 记录条数（入场人次，VIP 多次计多人次）；</li>
 *   <li>核销率 {@code verifyRate} = 已核销票券数 / 出票量，4 位小数，分母为 0 返回 {@code null}；</li>
 *   <li>退款额 {@code refundAmount} 采「按该票种在本订单明细金额占比分摊」口径
 *       （{@code refund_apply} 无 {@code ticket_type_id}，单票种订单分摊系数为 1）。</li>
 * </ul>
 *
 * <p><b>金额单位</b>：{@code salesAmount / refundAmount / netIncome / price} 为「分」
 * （{@code Long}，Jackson 统一序列化为字符串）；附带的 {@code *Yuan} 为「元」
 * （{@code BigDecimal}，2 位小数，仅便于人读）。
 *
 * @param ticketTypeId   票种 ID
 * @param name           票种名
 * @param eventId        活动 ID
 * @param eventTitle     活动标题
 * @param sessionId      场次 ID（通用票为 null）
 * @param sessionName    场次名（通用票为 null）
 * @param ticketCategory 票种类别：NORMAL / VIP
 * @param price          单价（分）
 * @param totalStock     总库存
 * @param soldStock      已售库存
 * @param lockedStock    锁定库存
 * @param availableStock 可售库存
 * @param soldQuantity   销量（Σ order_item.quantity）
 * @param orderCount     关联订单数（去重）
 * @param salesAmount    销售额（分）
 * @param salesAmountYuan 销售额（元）
 * @param refundAmount   退款额（分，按明细占比分摊）
 * @param refundAmountYuan 退款额（元）
 * @param netIncome      净收入（分）= salesAmount − refundAmount
 * @param issuedCount    出票量（非 VOIDED 且非 COMPENSATE）
 * @param voidedCount    作废数（VOIDED）
 * @param usedCount      已核销票券数（distinct ticket_id，is_revoked=0）
 * @param entryCount     入场人次（verify_record 条数，is_revoked=0）
 * @param verifyRate     核销率（4 位小数；分母 0 → null）
 * @param startTime      实际统计区间起（回显，可空）
 * @param endTime        实际统计区间止（回显，可空）
 */
public record TicketTypeStatsVo(
        Long ticketTypeId,
        String name,
        Long eventId,
        String eventTitle,
        Long sessionId,
        String sessionName,
        String ticketCategory,
        Long price,
        Integer totalStock,
        Integer soldStock,
        Integer lockedStock,
        Integer availableStock,
        long soldQuantity,
        long orderCount,
        Long salesAmount,
        BigDecimal salesAmountYuan,
        Long refundAmount,
        BigDecimal refundAmountYuan,
        Long netIncome,
        long issuedCount,
        long voidedCount,
        long usedCount,
        long entryCount,
        BigDecimal verifyRate,
        LocalDateTime startTime,
        LocalDateTime endTime) {
}
