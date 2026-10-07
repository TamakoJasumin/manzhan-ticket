package com.manzhan.domain.message.model;

import java.time.LocalDateTime;

/**
 * C 端发布留言结果（API-C-032 {@code data}）。
 *
 * <p>{@code status} 反映命中策略：{@code VISIBLE} 直接展示；
 * {@code PENDING}（intercept_type = REVIEW）转人工待审；
 * {@code HIDDEN}（intercept_type = REJECT）拦截不展示但仍落库留痕。
 *
 * @param messageId     留言 id
 * @param status        留言状态
 * @param statusText    状态中文名
 * @param interceptType 命中处理策略：NONE / REJECT / REVIEW / REPLACE
 * @param hitSensitive  是否命中拦截词
 * @param hitWords      命中的词（脱敏后回显，让用户知道改哪里）
 * @param publishTime   发布时间
 * @param noticeTip     提示文案（REJECT / REVIEW 时非空）
 */
public record MessagePublishView(
        Long messageId,
        String status,
        String statusText,
        String interceptType,
        boolean hitSensitive,
        String hitWords,
        LocalDateTime publishTime,
        String noticeTip) {
}