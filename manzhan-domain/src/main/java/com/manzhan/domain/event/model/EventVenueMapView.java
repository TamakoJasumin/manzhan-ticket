package com.manzhan.domain.event.model;

import java.math.BigDecimal;

/**
 * 活动场馆地图 / 导航视图（API-C-120）。
 *
 * <p>{@code longitude / latitude} 可能为 {@code null}（建活动时允许只填文字地址），
 * 由 {@link #located()} 明确表达「是否可定位」，避免调用方用 {@code != null}
 * 逐个判断而漏掉「经度有、纬度没有」这种半截数据。
 *
 * @param venue     场馆名
 * @param address   详细地址
 * @param longitude 经度（可空）
 * @param latitude  纬度（可空）
 */
public record EventVenueMapView(
        String venue,
        String address,
        BigDecimal longitude,
        BigDecimal latitude) {

    /** 经纬度是否齐全（两者都有才算可定位）。 */
    public boolean located() {
        return longitude != null && latitude != null;
    }
}
