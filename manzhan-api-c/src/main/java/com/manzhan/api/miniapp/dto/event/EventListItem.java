package com.manzhan.api.miniapp.dto.event;

import java.time.LocalDateTime;

/**
 * API-C-005 活动列表项（契约字段名逐条对齐）。
 *
 * <p>与 domain 的 {@code EventListItem} 字段几乎一致，但<b>刻意不透传经纬度</b>：
 * 列表页不渲染地图，输出经纬度只是给 JSON 增肥。详情接口需要时再取。
 *
 * @param eventId         活动 ID
 * @param title           标题
 * @param subtitle        副标题（可空）
 * @param coverUrl        封面图
 * @param eventType       TICKET / SIGNUP / MIXED
 * @param startTime       开始时间
 * @param endTime         结束时间
 * @param city            城市
 * @param venue           场馆
 * @param status          固定 ON_SALE
 * @param minPrice        最低票价（分）；无有效票种为 null
 * @param maxPrice        最高票价（分）；无有效票种为 null
 * @param ticketTypeCount 可售票种数
 */
public record EventListItem(
        Long eventId,
        String title,
        String subtitle,
        String coverUrl,
        String eventType,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String city,
        String venue,
        String status,
        Long minPrice,
        Long maxPrice,
        long ticketTypeCount) {
}