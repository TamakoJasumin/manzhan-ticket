package com.manzhan.domain.event.model;

/**
 * EVT-14 活动复制结果（ADM-C08）。
 *
 * <p>复制策略（用户已冻结）：<b>结构复制 + 库存归零 + 开售时间清空 + 新活动 DRAFT</b>。
 * 新活动不继承源活动的上下架状态、发布/下架时间与浏览量；
 * 新票种库存与开售时间一律重置；场次与票种结构照搬并重映射 {@code sessionId}。
 *
 * @param id              新活动 ID
 * @param title           新活动标题
 * @param status          新活动状态（恒为 {@code DRAFT}）
 * @param sessionCount    复制的场次数量
 * @param ticketTypeCount 复制的票种数量
 */
public record EventCopyResult(
        Long id,
        String title,
        String status,
        int sessionCount,
        int ticketTypeCount) {
}
