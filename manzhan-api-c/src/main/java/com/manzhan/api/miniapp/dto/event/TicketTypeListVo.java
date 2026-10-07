package com.manzhan.api.miniapp.dto.event;

import java.util.List;

/**
 * API-C-008 票种列表响应（<b>非分页</b>：契约 {@code data} 直接是对象）。
 *
 * <p><b>{@code priceRange} 的展示口径</b>（契约）：单票种显示单值 {@code 56}；
 * 多票种显示区间 {@code 56-328}；无有效票种为 {@code null}。
 * 由服务层算好（避免各端展示口径不一），单位仍是<b>分</b>，由前端除以 100 展示。
 *
 * @param ticketTypeCount 票种数量（前端展示「共 N 种」）
 * @param priceRange      价格区间展示串（分）
 * @param list            票种数组
 */
public record TicketTypeListVo(
        int ticketTypeCount,
        String priceRange,
        List<TicketTypeVo> list) {

    /**
     * 由票种列表算出价格区间。
     *
     * <p><b>只统计可售（{@code onSale}）票种</b>：已停售 / 未开售 / 已售罄的票种
     * 不该出现在价格区间里，否则页面会显示「56-0」这种把 0 元算进去的区间。
     */
    public static TicketTypeListVo of(List<TicketTypeVo> ticketTypes) {
        Long min = null;
        Long max = null;
        for (TicketTypeVo vo : ticketTypes) {
            if (!vo.onSale() || vo.price() == null) {
                continue;
            }
            min = min == null ? vo.price() : Math.min(min, vo.price());
            max = max == null ? vo.price() : Math.max(max, vo.price());
        }
        String range = null;
        if (min != null && max != null) {
            range = min.equals(max) ? String.valueOf(min) : min + "-" + max;
        }
        return new TicketTypeListVo(ticketTypes.size(), range, ticketTypes);
    }
}