package com.manzhan.api.miniapp.dto.message;

import java.time.LocalDateTime;
import java.util.List;

/**
 * API-C-031 留言列表项（免登录，<b>只返回 VISIBLE</b>，BR-MSG-006）。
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
 * @param content       留言内容
 * @param images        图片 URL 数组
 * @param isOfficial    是否含官方回复
 * @param replyContent  官方回复内容
 * @param replyTime     官方回复时间
 * @param likeCount     点赞数（本期恒为 0，字段预留）
 * @param publishTime   发布时间
 */
public record MessageListVo(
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
