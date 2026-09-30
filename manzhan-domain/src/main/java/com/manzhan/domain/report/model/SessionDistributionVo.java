package com.manzhan.domain.report.model;

import java.time.LocalDate;
import java.util.List;

/**
 * DASH-04 票种销量与场次分布（ADM-B04），供前端堆叠图直接消费。
 *
 * <p><b>结构</b>：{@code ticketTypes} 是图例（横轴维度，按总销量降序），
 * {@code sessions} 是每个场次的一根柱子，柱内 {@code items} 是该场次各票种的构成。
 * 前端渲染时以 {@code ticketTypes} 为系列、{@code sessions} 为分类做堆叠。
 *
 * <p><b>数据源</b>：与 DASH-03 同源（已支付订单的 {@code order_item}）；
 * 场次维度取 {@code order_item.session_id}，通用票（{@code session_id} 为空）不计入场次柱。
 *
 * @param ticketTypes 图例：出现过的票种及其总销量
 * @param sessions    每个场次的票种销量构成
 */
public record SessionDistributionVo(List<LegendItem> ticketTypes,
                                    List<SessionRow> sessions) {

    /** 图例项（票种维度汇总）。 */
    public record LegendItem(Long ticketTypeId, String ticketTypeName, long totalQuantity) {
    }

    /** 单个场次的柱子。 */
    public record SessionRow(Long sessionId,
                             String sessionName,
                             LocalDate sessionDate,
                             long totalQuantity,
                             List<Slice> items) {
    }

    /** 柱内切片：某场次下某票种的销量。 */
    public record Slice(Long ticketTypeId, String ticketTypeName, long quantity) {
    }
}
