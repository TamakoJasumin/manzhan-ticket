package com.manzhan.api.admin.integration.map;

import com.fasterxml.jackson.databind.JsonNode;
import com.manzhan.api.admin.config.MapProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 腾讯位置服务（WebService API）客户端：逆地理编码 + POI 搜索。
 *
 * <p><b>三条铁律</b>（每一条都对应一个真实事故形态）：
 * <ol>
 *   <li><b>任何异常都吞成 empty</b>。地图是「锦上添花」能力：腾讯超时 / key 失效 /
 *       配额用尽时，运营仍必须能把活动保存下去。若让它抛 500，运营看到的是
 *       「保存失败」，实际是地图挂了 —— 归因错位，且责任人不是他。</li>
 *   <li><b>日志绝不出现完整 URL</b>。key 拼在 query 里，而 Spring 的
 *       {@code RestClientException#getMessage()} 恰好会把 URI 打进去。故统一走
 *       {@link #redact} 把 key 替换成 {@code ***}。</li>
 *   <li><b>不解析未知字段的强类型</b>。腾讯加字段是常态，用 {@link JsonNode} 取值
 *       比定义十几个嵌套 record 更抗变化（字段缺失只会得到 {@code MissingNode}）。</li>
 * </ol>
 *
 * <p><b>坐标系</b>：腾讯返回的是 GCJ-02，与微信 {@code wx.openLocation} 同源，
 * 可直接落库给小程序用 —— 不要在这里做任何 BD-09 / WGS-84 转换。
 */
@Component
public class TencentMapClient {

    private static final Logger log = LoggerFactory.getLogger(TencentMapClient.class);

    /** 腾讯业务码：0 = 成功；其余（311 无结果 / 121 key 非法 / 120 配额超限…）一律按「查不到」处理 */
    private static final int STATUS_OK = 0;

    private final MapProperties properties;
    private final RestClient mapRestClient;

    public TencentMapClient(MapProperties properties, RestClient mapRestClient) {
        this.properties = properties;
        this.mapRestClient = mapRestClient;
    }

    /**
     * 逆地理编码：坐标 → 城市 / 区县 / 地址。
     *
     * @return 查不到（含未配置 key、腾讯无结果、网络异常）时返回 {@link Optional#empty()}
     */
    public Optional<MapGeocodeResult> reverse(BigDecimal longitude, BigDecimal latitude) {
        if (!properties.isConfigured()) {
            return Optional.empty();
        }
        try {
            JsonNode root = mapRestClient.get()
                    .uri(b -> b.path("/ws/geocoder/v1/")
                            // 腾讯的 location 是「纬度,经度」——写反了不会报错，只会给出海里某个点
                            .queryParam("location", latitude.toPlainString() + "," + longitude.toPlainString())
                            .queryParam("key", properties.getKey())
                            .queryParam("get_poi", 0)
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (!isOk(root)) {
                return Optional.empty();
            }
            JsonNode result = root.path("result");
            String city = text(result.path("address_component").path("city"));
            String district = text(result.path("address_component").path("district"));
            String address = text(result.path("address"));
            String recommend = text(result.path("formatted_addresses").path("recommend"));
            if (address == null && recommend == null) {
                return Optional.empty();
            }
            return Optional.of(new MapGeocodeResult(city, district, address, recommend));
        } catch (Exception e) {
            log.warn("地图逆地理调用失败：{}", redact(e));
            return Optional.empty();
        }
    }

    /**
     * POI 搜索：关键字 → 候选地点（会展中心、场馆名常用）。
     *
     * @param keyword 关键字（调用方已做长度/空白校验）
     * @param region  地域倾向（城市名或 adcode；空白则不限制）
     * @param pageSize 期望条数（调用方已夹紧上限）
     */
    public List<MapGeocodeResult.Poi> suggest(String keyword, String region, int pageSize) {
        if (!properties.isConfigured()) {
            return List.of();
        }
        try {
            JsonNode root = mapRestClient.get()
                    .uri(b -> {
                        var uri = b.path("/ws/place/v1/suggestion/")
                                .queryParam("keyword", keyword)
                                .queryParam("page_size", pageSize)
                                .queryParam("key", properties.getKey());
                        if (region != null && !region.isBlank()) {
                            // region_fix=1：限定在 region 内召回。不锁定就搜「国家会展中心」
                            // 会先给出天津/广州的同名场馆，运营极易选错城市。
                            uri = uri.queryParam("region", region.trim()).queryParam("region_fix", 1);
                        }
                        return uri.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (!isOk(root)) {
                return List.of();
            }
            JsonNode data = root.path("data");
            if (!data.isArray()) {
                return List.of();
            }
            List<MapGeocodeResult.Poi> list = new ArrayList<>(data.size());
            for (JsonNode node : data) {
                BigDecimal lng = decimal(node.path("location").path("lng"));
                BigDecimal lat = decimal(node.path("location").path("lat"));
                if (lng == null || lat == null) {
                    continue; // 没有坐标的候选点选了也没用，直接丢
                }
                list.add(new MapGeocodeResult.Poi(
                        text(node.path("id")),
                        text(node.path("title")),
                        text(node.path("address")),
                        cityOf(node),
                        lng,
                        lat));
            }
            return list;
        } catch (Exception e) {
            log.warn("地图 POI 搜索调用失败：{}", redact(e));
            return List.of();
        }
    }

    /** 腾讯业务码判定；{@code null} / 缺 status 一律视为失败。 */
    private static boolean isOk(JsonNode root) {
        if (root == null) {
            return false;
        }
        int status = root.path("status").asInt(-1);
        if (status != STATUS_OK) {
            // 只打业务码与 message，不打 URI：URI 里有 key
            log.info("地图接口返回非 0：status={}, message={}", status, text(root.path("message")));
            return false;
        }
        return true;
    }

    /**
     * 从 suggestion 结果项里取城市名。
     *
     * <p><b>★ 字段在项根部，不在 {@code ad_info} 下</b>：腾讯有两个长得很像的接口 ——
     * {@code place/v1/search} 把省市区塞进嵌套的 {@code ad_info}，而
     * {@code place/v1/suggestion}（本项目用的这个）返回的是<b>扁平</b>的
     * {@code adcode / province / city / district}。照 search 的形状取会永远拿到 null，
     * 且不报错（2026-10-29 实测：搜「国家会展中心」返回
     * {@code province="上海市" city="上海市" district="青浦区"}，无 {@code ad_info} 节点）。
     *
     * <p>仍保留 province 回落：部分行政区（尤其港澳台与部分直辖市辖区）只填 province。
     */
    private static String cityOf(JsonNode item) {
        String city = text(item.path("city"));
        return city != null ? city : text(item.path("province"));
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String value = text(node);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 脱敏异常信息：把 key 换成 {@code ***}。
     *
     * <p>{@code key} 为空时**不能**直接 {@code replace("")} —— 那会在每个字符之间插入
     * {@code ***}，把日志变成垃圾。故先判空。
     */
    private String redact(Exception e) {
        String message = e.getMessage() == null ? "" : e.getMessage();
        String key = properties.getKey();
        if (key != null && !key.isBlank()) {
            message = message.replace(key, "***");
        }
        return e.getClass().getSimpleName() + ": " + message;
    }
}
