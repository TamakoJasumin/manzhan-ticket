package com.manzhan.domain.event.model;

import java.time.LocalDateTime;

/**
 * C 端票种（API-C-008 {@code list[]} 元素）。
 *
 * <p><b>{@code onSale} 与 {@code soldOut} 是两个不同维度</b>：
 * {@code onSale} 由 {@code status = ON_SALE} + {@code sale_start_time / sale_end_time} 决定；
 * {@code soldOut} 由 {@code available_stock = 0} 决定（BR-STK-010）。
 * 一个票种可能「已开售但售罄」，前端要分别置灰与标「售罄」。
 *
 * @param ticketTypeId   票种 id
 * @param name           票种名
 * @param sessionId      绑定场次（null = 全场通用）
 * @param sessionName    场次名
 * @param ticketCategory 票种类别：NORMAL / VIP
 * @param price          单价（分）
 * @param originalPrice  划线价（分）；null = 不展示
 * @param priceDesc      价格说明
 * @param entryLimit     入场次数上限（1 = 单次；N = VIP 多次）
 * @param limitPerOrder  每单上限（默认 6）
 * @param availableStock 当前可售余量
 * @param onSale         是否处于可售时间窗
 * @param soldOut        是否售罄
 * @param saleStartTime  开售时间（null = 立即开售）
 * @param saleEndTime    停售时间（null = 不限）
 * @param sort           C 端标签展示顺序（值大者靠前）
 * @param description    票种详情
 * @param purchaseNotice 购票须知
 */
public record TicketTypeView(
        Long ticketTypeId,
        String name,
        Long sessionId,
        String sessionName,
        String sessionBindType,
        String ticketCategory,
        Long price,
        Long originalPrice,
        String priceDesc,
        Integer entryLimit,
        Integer limitPerOrder,
        Integer limitPerIdcard,
        String limitScope,
        int totalStock,
        int availableStock,
        boolean onSale,
        boolean soldOut,
        LocalDateTime saleStartTime,
        LocalDateTime saleEndTime,
        String status,
        Integer sort,
        String description,
        String purchaseNotice) {

    /** 是否按天购票（绑定单场次）。前端据此决定是否强制用户先选场次。 */
    public boolean byDay() {
        return "SINGLE_SESSION".equals(sessionBindType) || sessionId != null;
    }
}