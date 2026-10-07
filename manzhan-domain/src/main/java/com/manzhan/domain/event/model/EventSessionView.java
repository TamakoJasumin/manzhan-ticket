package com.manzhan.domain.event.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * C 端场次（API-C-007 数组元素 / API-C-006 内嵌）。
 *
 * <p><b>{@code status} 与 {@code soldOut} 是两个正交维度</b>：
 * {@code status} 是运营配置（场次是否启用），{@code soldOut} 是容量计算结果。
 * 一个「已停用」的场次可能同时「已售罄」，前端要分别置灰与标「售罄」。
 *
 * @param sessionId         场次 id
 * @param sessionName       场次名（如「11月15日」）
 * @param sessionDate       场次日期（按天购票的匹配维度，BR-BUY-008）
 * @param startTime         开始时间（可空）
 * @param endTime           结束时间（可空，跨天时为次日）
 * @param capacity          容量上限（null = 不限）
 * @param soldCount         已售票数（该场次各票种 {@code sold_stock} 之和）
 * @param soldOut           是否售罄（{@code soldCount ≥ capacity}）
 * @param status            场次状态：ENABLED / DISABLED
 * @param checkinRule       检票规则：DATE_MATCH / TIME_WINDOW / ANY_TIME
 * @param entryLimitDefault 本场次默认入场次数上限（票种未单独配置时取此值）
 */
public record EventSessionView(
        Long sessionId,
        String sessionName,
        LocalDate sessionDate,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer capacity,
        long soldCount,
        boolean soldOut,
        String status,
        String checkinRule,
        Integer entryLimitDefault) {

    /** 是否启用（等价 {@code status = ENABLED}）。 */
    public boolean enabled() {
        return "ENABLED".equals(status);
    }
}