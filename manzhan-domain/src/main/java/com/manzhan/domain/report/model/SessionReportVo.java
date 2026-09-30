package com.manzhan.domain.report.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * RPT-07 场次报表（ADM-M02）。
 *
 * <p><b>口径</b>（与 {@code ReportService} 的核销口径保持一致）：
 * <ul>
 *   <li>售票量 {@code soldCount} = 该场次 {@code ticket} 数（排除 {@code VOIDED} 已作废）</li>
 *   <li>已核销票券数 {@code verifiedTicketCount} = {@code verify_record}（{@code is_revoked=0}）
 *       中<b>去重</b>后的票券数（VIP 多次入场只算 1 张票）</li>
 *   <li>入场量 {@code entryCount} = {@code verify_record}（{@code is_revoked=0}）条数，
 *       即「入场人次」（VIP 多次核销计多人次）</li>
 *   <li>核销率 {@code verifyRate} = 已核销票券数 / 售票量，4 位小数</li>
 *   <li>上座率 {@code seatRate} = 入场人次 / 座位容量；{@code event_session.capacity}
 *       为空或 ≤0 时<b>退化用售票量作分母</b>（并在 {@code seatBase} 字段标明实际分母），
 *       两者都为 0 时为 {@code null}（前端显示「—」）</li>
 * </ul>
 *
 * <p><b>金额单位</b>：{@code salesAmount} 为「分」（Long，Jackson 统一序列化为字符串），
 * {@code salesAmountYuan} 为「元」（BigDecimal，2 位小数，仅便于人读）。二者同源，
 * 前端展示用「元」，计算用「分」。
 *
 * @param sessionCount        场次总数
 * @param soldTicketCount     售票量合计
 * @param verifiedTicketCount 已核销票券数合计
 * @param entryCount          入场人次合计
 * @param salesAmount         销售额合计（分）
 * @param salesAmountYuan     销售额合计（元）
 * @param verifyRate          整体核销率
 * @param list                逐场次明细
 */
public record SessionReportVo(long sessionCount,
                              long soldTicketCount,
                              long verifiedTicketCount,
                              long entryCount,
                              Long salesAmount,
                              BigDecimal salesAmountYuan,
                              BigDecimal verifyRate,
                              List<SessionRow> list) {

    /** 单个场次的报表行。 */
    public record SessionRow(Long sessionId,
                             String sessionName,
                             LocalDate sessionDate,
                             Integer capacity,
                             long soldCount,
                             long verifiedTicketCount,
                             long entryCount,
                             Long salesAmount,
                             BigDecimal salesAmountYuan,
                             BigDecimal verifyRate,
                             BigDecimal seatRate,
                             String seatBase) {

        /** 上座率分母来源说明：{@code CAPACITY} 座位容量 / {@code SOLD} 售票量（容量未配置时的退化口径）。 */
        public static final String SEAT_BASE_CAPACITY = "CAPACITY";
        public static final String SEAT_BASE_SOLD = "SOLD";
    }
}
