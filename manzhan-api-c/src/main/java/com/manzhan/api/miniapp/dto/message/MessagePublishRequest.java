package com.manzhan.api.miniapp.dto.message;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API-C-032 发布留言请求体。
 *
 * @param content 留言内容（1–1000 字）
 * @param images  图片 URL 数组（数量上限读配置 {@code upload.max_count}）
 */
public record MessagePublishRequest(
        @NotBlank(message = "留言内容不能为空")
        @Size(max = 1000, message = "留言内容长度需在 1-1000 字之间")
        String content,
        List<String> images) {
}
