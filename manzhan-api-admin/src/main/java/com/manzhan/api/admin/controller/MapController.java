package com.manzhan.api.admin.controller;

import com.manzhan.api.admin.config.MapProperties;
import com.manzhan.api.admin.dto.map.MapGeocodeVo;
import com.manzhan.api.admin.dto.map.MapPoiListVo;
import com.manzhan.api.admin.integration.map.MapGeocodeResult;
import com.manzhan.api.admin.integration.map.TencentMapClient;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

/**
 * 地图服务代理（ADM-MAP：逆地理编码 / POI 搜索）。
 *
 * <p><b>为什么不让浏览器直连腾讯 WebService</b>：WebService 是按次计费资源，
 * 而浏览器请求没有固定出口 IP，腾讯的 IP 白名单对它形同虚设。收敛在服务端后，
 * 超时 / 降级 / 日志脱敏才有落点，前端拿到的永远是「地址字符串」。
 * 浏览器侧只负责渲染瓦片 —— ⚠️ 注意本项目两处用的是**同一个 key**（见 {@link com.manzhan.api.admin.config.MapProperties} 类注释）。
 *
 * <p><b>只服务活动编辑页</b>（{@code /event/edit}）：权限照 EVT-03/04 的
 * {@code adm:event:update} 或 {@code adm:event:create}。不给 {@code adm:event:view}、
 * 也不做「仅登录」—— 只读观察者拿到地址也用不上，白送计费额度而已。
 *
 * <p><b>契约位置</b>：{@code docs/API-CONTRACTS.md} 管理端篇 §4.21（API-MAP-01/02）。
 * 本接口<b>不占用新错误码段</b>：配置缺失与无结果由响应体的
 * {@code configured} / {@code found} 表达（理由见 {@link MapGeocodeVo} 类注释）。
 */
@RestController
@RequestMapping("/api/admin/map")
@Tag(name = "地图服务", description = "腾讯位置服务代理：逆地理编码 / POI 搜索（仅活动编辑页使用）")
public class MapController {

    /** 关键字长度上限：腾讯侧上限 40，超长会被截断且结果不可控，直接在入口拒掉 */
    private static final int KEYWORD_MAX_LENGTH = 40;

    /** POI 条数上限：前端列表只滚一屏，多要等于多花配额 */
    private static final int POI_PAGE_SIZE_MAX = 20;

    private final MapProperties properties;
    private final TencentMapClient tencentMapClient;

    public MapController(MapProperties properties, TencentMapClient tencentMapClient) {
        this.properties = properties;
        this.tencentMapClient = tencentMapClient;
    }

    /**
     * ADM-MAP-01 逆地理编码：坐标 → 城市 / 区县 / 地址。
     *
     * <p>{@code configured=false} 时直接短路返回，<b>不出网</b> —— 没配 key 还发请求
     * 只会换来一个 121（key 非法）业务码，白白多一次超时等待。
     */
    @GetMapping("/geocode")
    @PreAuthorize("@admAuth.has('adm:event:update') or @admAuth.has('adm:event:create')")
    @Operation(summary = "逆地理编码",
            description = "管理端地图选点专用；configured=false 表示服务端未配置地图 key（前端应隐藏地址回填）")
    public R<MapGeocodeVo> geocode(
            @RequestParam BigDecimal longitude,
            @RequestParam BigDecimal latitude) {
        validateCoordinate(longitude, latitude);
        if (!properties.isConfigured()) {
            return R.ok(new MapGeocodeVo(false, false, null, null, null, null, longitude, latitude));
        }
        return tencentMapClient.reverse(longitude, latitude)
                .map(r -> new MapGeocodeVo(true, true, r.city(), r.district(),
                        r.address(), r.bestAddress(), longitude, latitude))
                .map(R::ok)
                .orElseGet(() -> R.ok(new MapGeocodeVo(true, false, null, null, null, null, longitude, latitude)));
    }

    /**
     * ADM-MAP-02 POI 搜索：关键字 → 候选地点。
     *
     * <p>地域默认取 {@code manzhan.map.default-region}（现为「南宁」）并锁定
     * {@code region_fix=1}：不锁定的话搜「会展中心」会先给出天津/广州的同名场馆，
     * 运营极易把活动坐标填到另一个城市。
     */
    @GetMapping("/poi")
    @PreAuthorize("@admAuth.has('adm:event:update') or @admAuth.has('adm:event:create')")
    @Operation(summary = "POI 搜索",
            description = "按关键字搜索场馆/地标；configured=false 表示服务端未配置地图 key（前端应隐藏搜索框）")
    public R<MapPoiListVo> poi(
            @RequestParam String keyword,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) Integer pageSize) {
        String kw = keyword == null ? "" : keyword.trim();
        if (kw.isEmpty()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "搜索关键字不能为空");
        }
        if (kw.length() > KEYWORD_MAX_LENGTH) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(),
                    "搜索关键字不能超过 " + KEYWORD_MAX_LENGTH + " 个字符");
        }
        if (!properties.isConfigured()) {
            return R.ok(new MapPoiListVo(false, List.of()));
        }
        String region = city != null && !city.isBlank() ? city : properties.getDefaultRegion();
        int size = pageSize == null ? properties.getPoiPageSize() : Math.min(pageSize, POI_PAGE_SIZE_MAX);
        if (size <= 0) {
            size = properties.getPoiPageSize();
        }
        List<MapGeocodeResult.Poi> hits = tencentMapClient.suggest(kw, region, size);
        List<MapPoiListVo.Poi> list = hits.stream()
                .map(p -> new MapPoiListVo.Poi(p.id(), p.title(), p.address(), p.city(),
                        p.longitude(), p.latitude()))
                .toList();
        return R.ok(new MapPoiListVo(true, list));
    }

    /**
     * 坐标合法性：范围 + 拒绝 {@code (0,0)}。
     *
     * <p>为什么单独拒 {@code (0,0)}：它在数值上完全合法，但落点在几内亚湾，
     * 一旦存进库，小程序会把所有用户导航到非洲。管理端选点控件本身也会拦，
     * 这里是纵深防御（接口可被脚本直接调）。
     */
    private static void validateCoordinate(BigDecimal longitude, BigDecimal latitude) {
        if (longitude == null || latitude == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "经纬度不能为空");
        }
        if (longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0
                || latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "经纬度超出范围");
        }
        if (longitude.signum() == 0 && latitude.signum() == 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR.code(), "经纬度不能同时为 0");
        }
    }
}
