package com.manzhan.api.admin.integration.map;

import java.math.BigDecimal;

/**
 * 逆地理编码结果（腾讯 {@code ws/geocoder/v1} 的归一化投影）。
 *
 * <p>刻意<b>不</b>透传腾讯的原始 {@code result}：那个对象有十几个字段
 * （{@code address_reference} / {@code ad_info} / {@code pois} …），
 * 前端只需要「填进表单的四段文案」，多给字段等于给兼容性上枷锁。
 *
 * @param city      城市（腾讯口径如「上海市」；可能为空 —— 港澳台与海外点常缺）
 * @param district  区县
 * @param address   标准地址（腾讯 {@code result.address}）
 * @param recommend 推荐地址（腾讯 {@code formatted_addresses.recommend}，更像人话，前端优先用它）
 */
public record MapGeocodeResult(
        String city,
        String district,
        String address,
        String recommend) {

    /**
     * 取「最适合填进表单」的那一条：recommend > address > 拼接。
     *
     * <p>顺序理由是实测口径：腾讯的 {@code address} 常把「上海市青浦区」重复进
     * {@code recommend}，而 {@code recommend} 会省掉「中国上海市」这种前缀，
     * 更接近运营手填的习惯（「崧泽大道 333 号」）。
     */
    public String bestAddress() {
        if (recommend != null && !recommend.isBlank()) {
            return recommend;
        }
        if (address != null && !address.isBlank()) {
            return address;
        }
        return null;
    }

    /** POI 搜索结果（腾讯 {@code ws/place/v1/suggestion} 的一项）。 */
    public record Poi(
            String id,
            String title,
            String address,
            String city,
            BigDecimal longitude,
            BigDecimal latitude) {
    }
}
