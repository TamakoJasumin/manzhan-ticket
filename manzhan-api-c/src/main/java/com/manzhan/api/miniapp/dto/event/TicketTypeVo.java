package com.manzhan.api.miniapp.dto.event;

import java.time.LocalDateTime;

/**
 * API-C-008 票种（{@code list[]} 元素）。
 *
 * @param ticketTypeId   票种 ID
 * @param name           票种名称
 * @param sessionId      绑定场次（通用票为 null）
 * @param sessionBindType EVENT_WIDE（全场通用）/ SINGLE_SESSION（按天）
 * @param ticketCategory NORMAL / VIP
 * @param price          单价（分）
 * @param originalPrice  划线原价（分，可空）
 * @param priceDesc      价格说明
 * @param availableStock 可售库存
 * @param totalStock     总库存
 * @param entryLimit     入场次数上限（普通 1 / VIP N）
 * @param limitPerOrder  每单上限（默认 6）
 * @param limitPerIdcard 每身份证累计上限（默认 1，一证一票）
 * @param limitScope     PER_EVENT / PER_SESSION / PER_TICKET_TYPE
 * @param saleStartTime  开售时间（null = 立即开售）
 * @param saleEndTime    停售时间（null = 不限）
 * @param status         DRAFT / ON_SALE / OFF_SHELF / SOLD_OUT
 * @param onSale         当前是否可售（在售期内且未售罄）
 * @param soldOut        是否售罄
 * @param description    票种详情说明
 * @param purchaseNotice 购票须知
 */
public record TicketTypeVo(
        Long ticketTypeId,
        String name,
        Long sessionId,
        String sessionBindType,
        String ticketCategory,
        Long price,
        Long originalPrice,
        String priceDesc,
        int availableStock,
        int totalStock,
        Integer entryLimit,
        Integer limitPerOrder,
        Integer limitPerIdcard,
        String limitScope,
        LocalDateTime saleStartTime,
        LocalDateTime saleEndTime,
        String status,
        boolean onSale,
        boolean soldOut,
        String description,
        String purchaseNotice) {
}