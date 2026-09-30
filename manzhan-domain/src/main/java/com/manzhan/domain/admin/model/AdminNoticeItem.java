package com.manzhan.domain.admin.model;

import java.time.LocalDateTime;

/**
 * 管理端顶部栏的一则站内提示（COM-02）。
 *
 * <p>取自 {@code notice} 表的已发布公告（不是富文本全文，只给列表需要的字段，
 * 避免把整篇 HTML 正文刷到顶部栏）。
 *
 * @param id          公告 id
 * @param title       公告标题
 * @param noticeType  公告类型：SITE 全站 / HOME 首页弹窗 / EVENT 活动公告
 * @param isTop       是否置顶
 * @param publishTime 发布时间
 */
public record AdminNoticeItem(
        Long id,
        String title,
        String noticeType,
        Boolean isTop,
        LocalDateTime publishTime) {
}
