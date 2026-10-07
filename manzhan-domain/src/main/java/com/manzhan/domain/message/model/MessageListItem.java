package com.manzhan.domain.message.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端留言列表项（API-C-031 {@code list[]} 元素，免登录）。
 *
 * <p><b>★ 只展示 {@code VISIBLE}</b>（BR-MSG-006）：{@code PENDING} / {@code HIDDEN} /
 * {@code DELETED} 一律不出现在 C 端列表。
 *
 * <p>{@code replyContent} 对应管理端回复（API-MSG-09 写入）；C 端<b>展示官方标识</b>，
 * 让用户分辨「这条是官方回的」。
 *
 * @param messageId     留言 id
 * @param eventId       活动 id
 * @param userId        发布者 id
 * @param userNo        发布者展示 ID
 * @param nickname      发布者昵称（脱敏）
 * @param content       留言内容
 * @param images        图片 URL 数组
 * @param isOfficial    是否官方回复（{@code replyContent} 非空即为官方内容）
 * @param replyContent  官方回复内容
 * @param replyTime     官方回复时间
 * @param likeCount     点赞数（本期恒为 0，字段预留）
 * @param publishTime   发布时间
 */
public record MessageListItem(
        Long messageId,
        Long eventId,
        Long userId,
        String userNo,
        String nickname,
        String content,
        List<String> images,
        boolean isOfficial,
        String replyContent,
        LocalDateTime replyTime,
        long likeCount,
        LocalDateTime publishTime) {
}