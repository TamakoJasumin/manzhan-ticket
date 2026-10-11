package com.manzhan.api.miniapp.dto.subscribe;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * 订阅消息模板（API-C-119）。
 *
 * @param scene       订阅场景
 * @param templateIds 模板 ID 列表；未配置时为空数组
 */
public record SubscribeTemplateVo(
        @Schema(description = "订阅场景") String scene,
        @Schema(description = "模板 ID 列表；未配置时为空数组") List<String> templateIds) {
}
