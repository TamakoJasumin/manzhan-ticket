package com.manzhan.api.miniapp.dto.realname;

/**
 * API-C-030 删除实名响应。
 *
 * @param realnameId 被删除的实名 ID
 * @param total      删除后剩余条数（前端据此刷新计数与默认实名选中态）
 */
public record RealnameDeleteVo(Long realnameId, long total) {
}
