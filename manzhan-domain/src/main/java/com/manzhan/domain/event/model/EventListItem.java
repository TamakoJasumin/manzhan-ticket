package com.manzhan.domain.event.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * C 端活动列表项（API-C-005 {@code list[]} 元素）。
 *
 * <p><b>只返回 ON_SALE</b>（契约 API-C-005 业务规则）；已购票用户对
 * {@code OFF_SHELF} / {@code FINISHED} 活动的可见性由详情接口单独处理。
 *
 * @param eventId         活动 id
 * @param title           标题
 * @param subtitle        副标题 / 一句话卖点（可空）
 * @param coverUrl        封面图
 * @param eventType       活动类型：TICKET / SIGNUP / MIXED（报名 Tab 据此筛选）
 * @param status          活动状态（列表恒为 ON_SALE）
 * @param city            城市
 * @param venue           场馆
 * @param startTime       开始时间
 * @param endTime         结束时间
 * @param minPrice        最低票价（分）；无在售票种时为 null
 * @param maxPrice        最高票价（分）；无在售票种时为 null
 * @param ticketTypeCount 可售票种数
 * @param sessionCount    场次数
 * @param longitude       经度（详情页地图导航）
 * @param latitude        纬度
 */
public record EventListItem(
        Long eventId,
        String title,
        String subtitle,
        String coverUrl,
        String eventType,
        String status,
        String city,
        String venue,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long minPrice,
        Long maxPrice,
        long ticketTypeCount,
        long sessionCount,
        BigDecimal longitude,
        BigDecimal latitude) {
}