package com.manzhan.api.miniapp.dto.message;

import java.time.LocalDateTime;

/**
 * API-C-032 发布留言响应。
 *
 * <p><b>{@code status} 反映命中策略</b>：{@code VISIBLE} 直接展示；
 * {@code PENDING}（intercept_type = REVIEW）转人工待审；
 * {@code HIDDEN}（REJECT）拦截不展示但仍落库留痕。
 * 前端必须按 status 给出不同提示，否则用户发了没显示会以为是自己网络问题。
 *
 * @param messageId     留言 ID
 * @param status        留言状态
 * @param statusText    状态中文名
 * @param interceptType 命中处理策略（NONE / REJECT / REVIEW / REPLACE）
 * @param hitSensitive  是否命中拦截词
 * @param hitWords      命中的词（脱敏后回显，让用户知道改哪里）
 * @param createdAt     发布时间（契约 §5.8 API-C-032 响应表口径）
 * @param noticeTip     提示文案（命中时非空）
 */
public record MessagePublishVo(
        Long messageId,
        String status,
        String statusText,
        String interceptType,
        boolean hitSensitive,
        String hitWords,
        LocalDateTime createdAt,
        String noticeTip) {
}
