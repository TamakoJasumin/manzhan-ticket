package com.manzhan.domain.message.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端留言列表项（API-C-031 {@code list[]} 元素，免登录）。
 *
 * <p><b>★ 只展示 {@code VISIBLE}</b>（BR-MSG-006）：{@code PENDING} / {@code HIDDEN} /
 * {@code DELETED} 一律不出现在 C 端列表。
 *
 * <p><b>字段名以契约 §5.8「list[] 元素」响应表为准（2026-10-20 对齐）</b>：
 * <ul>
 *   <li>{@code createdAt}（原 {@code publishTime}）—— 前端 {@code format.dateTime()} 读的就是它，
 *       名字不一致会让留言时间**静默渲染成空串**（不是报错，所以线上很难发现）；</li>
 *   <li>{@code isTop} —— 契约要求，且列表本身已按 {@code is_top DESC} 排序，
 *       缺了它前端「置顶」标签永远不渲染；</li>
 *   <li>{@code avatarUrl} —— 契约要求，缺了它前端永远走昵称圆形兜底。</li>
 * </ul>
 *
 * <p>{@code replyContent} 对应管理端回复（API-MSG-09 写入）；C 端<b>展示官方标识</b>，
 * 让用户分辨「这条是官方回的」。
 *
 * @param messageId     留言 id
 * @param eventId       活动 id
 * @param userId        发布者 id
 * @param userNo        发布者展示 ID
 * @param nickname      发布者昵称（脱敏）
 * @param avatarUrl     发布者头像（原样透传，{@code demo://} 桥只在前端做）
 * @param content       留言内容
 * @param images        图片 URL 数组
 * @param isTop         是否置顶（同活动最多一条）
 * @param isOfficial    是否官方回复（{@code replyContent} 非空即为官方内容）
 * @param replyContent  官方回复内容
 * @param replyTime     官方回复时间
 * @param likeCount     点赞数（本期恒为 0，字段预留）
 * @param createdAt     发布时间（契约字段名，对应 {@code message.created_at}）
 */
public record MessageListItem(
        Long messageId,
        Long eventId,
        Long userId,
        String userNo,
        String nickname,
        String avatarUrl,
        String content,
        List<String> images,
        boolean isTop,
        boolean isOfficial,
        String replyContent,
        LocalDateTime replyTime,
        long likeCount,
        LocalDateTime createdAt) {
}
