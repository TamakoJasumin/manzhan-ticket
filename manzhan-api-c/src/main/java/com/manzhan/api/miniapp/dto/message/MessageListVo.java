package com.manzhan.api.miniapp.dto.message;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-031 留言列表项（免登录，<b>只返回 VISIBLE</b>，BR-MSG-006）。
 *
 * <p><b>字段名与顺序以契约 §5.8「list[] 元素」响应表为准（2026-10-20 对齐）</b>：
 * {@code avatarUrl} / {@code isTop} / {@code createdAt} 三个字段原先缺失或错名，
 * 前端 {@code _normalizeMessages} 按契约读这三位，实际拿到的是空的 ——
 * 表现是「留言时间空白、置顶标签永不出现、头像永远走昵称兜底」，
 * 因为 {@code format.dateTime(undefined)} 返回的是空串而不是报错，线上极难发现。
 *
 * <p><b>{@code isOfficial} 让前端区分「用户留言」与「官方回复」</b>：
 * 管理端回复后 {@code replyContent} 非空即视为官方内容，
 * 官方回复要展示官方标识，不能让用户以为是别人发的。
 *
 * @param messageId     留言 ID
 * @param eventId       活动 ID
 * @param userId        发布者 ID
 * @param userNo        发布者展示 ID
 * @param nickname      发布者昵称（脱敏）
 * @param avatarUrl     发布者头像（可空；原样透传，{@code demo://} 桥在前端做）
 * @param content       留言内容
 * @param images        图片 URL 数组
 * @param isTop         是否置顶（同活动最多一条）
 * @param isOfficial    是否含官方回复
 * @param replyContent  官方回复内容
 * @param replyTime     官方回复时间
 * @param likeCount     点赞数（本期恒为 0，字段预留）
 * @param createdAt     发布时间
 */
public record MessageListVo(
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
