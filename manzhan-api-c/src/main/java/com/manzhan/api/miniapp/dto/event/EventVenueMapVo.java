package com.manzhan.api.miniapp.dto.event;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

/**
 * 场馆地图 / 导航（API-C-120）。
 *
 * <p>{@code located} 是给前端的显式开关：为 {@code false} 时不要渲染地图，
 * 只展示 {@code venue + address} 文本。
 *
 * @param venue     场馆名
 * @param address   详细地址
 * @param longitude 经度（可空）
 * @param latitude  纬度（可空）
 * @param located   经纬度是否齐全
 */
public record EventVenueMapVo(
        @Schema(description = "场馆名") String venue,
        @Schema(description = "详细地址") String address,
        @Schema(description = "经度，未配置时为 null") BigDecimal longitude,
        @Schema(description = "纬度，未配置时为 null") BigDecimal latitude,
        @Schema(description = "经纬度是否齐全；false 时前端只展示文字地址") boolean located) {
}
