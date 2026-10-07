package com.manzhan.api.miniapp.dto.event;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * API-C-007 场次 / API-C-006 内嵌场次。
 *
 * <p><b>{@code sessionDate} 出参格式为 {@code yyyy-MM-dd}</b>（契约），
 * 而 {@link LocalDateTime} 走 {@code JacksonConfig} 的 {@code yyyy-MM-dd HH:mm:ss} ——
 * 两者是不同类型，不要混用，否则前端拿到带时分秒的「日期」。
 *
 * @param sessionId         场次 ID
 * @param sessionName       场次名称（如 11月15日）
 * @param sessionDate       场次日期（yyyy-MM-dd）
 * @param startTime         开始时间（可空）
 * @param endTime           结束时间（可空，跨天时为次日）
 * @param checkinRule       DATE_MATCH / TIME_WINDOW / ANY_TIME
 * @param entryLimitDefault 本场次默认入场次数上限
 * @param capacity          容量上限（可空）
 * @param status            ENABLED / DISABLED
 * @param soldOut           是否已售罄
 */
public record SessionVo(
        Long sessionId,
        String sessionName,
        LocalDate sessionDate,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String checkinRule,
        Integer entryLimitDefault,
        Integer capacity,
        String status,
        boolean soldOut) {
}