package com.manzhan.api.admin.dto.map;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.List;

/**
 * POI 搜索响应（ADM-MAP-02）。
 *
 * <p>{@code configured=false} 与空列表的区别同 {@link MapGeocodeVo}：
 * 前者是「部署没配 key，这个能力整体下线」，后者是「这个词没搜到」。
 * 前端据此决定「隐藏搜索框」还是「提示换个关键词」。
 *
 * @param configured 服务端是否已配置地图 key
 * @param list       候选地点（未配置或未命中时为空数组，<b>不是 null</b>）
 */
@Schema(description = "POI 搜索响应")
public record MapPoiListVo(

        @Schema(description = "服务端是否已配置地图 key")
        boolean configured,

        @Schema(description = "候选地点，未命中时为空数组")
        List<Poi> list) {

    /**
     * 候选地点。
     *
     * @param id        腾讯 POI id（仅用于前端列表 key，无业务含义）
     * @param title     地点名（如「南宁国际会展中心」）
     * @param address   地址
     * @param city      城市
     * @param longitude 经度（GCJ-02）
     * @param latitude  纬度（GCJ-02）
     */
    @Schema(description = "候选地点")
    public record Poi(

            @Schema(description = "腾讯 POI id，仅作列表 key")
            String id,

            @Schema(description = "地点名")
            String title,

            @Schema(description = "地址")
            String address,

            @Schema(description = "城市")
            String city,

            @Schema(description = "经度（GCJ-02）")
            BigDecimal longitude,

            @Schema(description = "纬度（GCJ-02）")
            BigDecimal latitude) {
    }
}
