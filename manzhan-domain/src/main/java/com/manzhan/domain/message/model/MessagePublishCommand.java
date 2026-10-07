package com.manzhan.domain.message.model;

import java.time.LocalDateTime;
import java.util.List;

/**
 * C 端发布留言命令（API-C-032）。
 *
 * @param content 留言内容（1-1000 字）
 * @param images  图片 URL 数组
 * @param ip      发布 IP（由 Controller 传入，用于风控留存；可为 null）
 */
public record MessagePublishCommand(String content, List<String> images, String ip) {

    /** 内容长度下限 */
    public static final int MIN_CONTENT_LENGTH = 1;

    /** 内容长度上限（{@code message.content VARCHAR(1000)}） */
    public static final int MAX_CONTENT_LENGTH = 1000;

    // 注意：图片数量上限<b>不在此定义为常量</b> —— 它是冻结参数
    // {@code upload.max_count}（§10.1 第 34 项，默认 5），
    // 由 {@code MessagePublishService} 读 {@code CommonProperties.C.Upload#maxCount}，
    // 以便运营调参而不必改代码。
}