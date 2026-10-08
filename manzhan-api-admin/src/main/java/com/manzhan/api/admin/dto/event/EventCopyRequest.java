package com.manzhan.api.admin.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * EVT-14 活动复制请求体（ADM-C08）。
 *
 * <p>整包可省略（{@code @RequestBody(required = false)} 或直接传 {@code {}}）：
 * {@code title} 省略时服务端默认取 {@code 原标题 + "-副本"}。
 *
 * @param title 新活动标题（可空）
 */
@Schema(description = "复制活动请求")
public record EventCopyRequest(

        @Schema(description = "新活动标题（省略则默认「原标题-副本」）")
        String title) {
}
