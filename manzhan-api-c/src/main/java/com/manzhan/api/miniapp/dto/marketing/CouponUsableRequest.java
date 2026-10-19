package com.manzhan.api.miniapp.dto.marketing;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API-C-118 优惠券可用性试算请求。
 *
 * <p><b>为什么传明细而不是金额</b>：金额一旦由客户端上传，服务端就得分两种情况——
 * 信它（可被篡改，用来骗出「满减额度」）或不信它（那就得自己算）。既然一定得自己算，
 * 索性只要 {@code ticketTypeId + quantity}，价格由服务端查库，口径与下单完全一致。
 *
 * <p>{@code grantIds} 为空时，服务端返回该用户<b>全部未使用</b>券的结论 ——
 * 这是选券面板的默认用法（一个请求拿全量，不需要先拉卡包再逐张试算）。
 *
 * @param eventId  本单活动 ID
 * @param items    本单明细（票种 + 数量）
 * @param grantIds 只试算指定的券（可选，≤100；为空则取全部未使用券）
 */
public record CouponUsableRequest(
        @NotNull(message = "缺少活动") Long eventId,
        @NotEmpty(message = "请选择票种") List<@Valid Item> items,
        @Size(max = 100, message = "一次最多试算 100 张券") List<Long> grantIds) {

    /**
     * 明细项。
     *
     * @param ticketTypeId 票种 ID
     * @param quantity     数量（≥1）
     */
    public record Item(
            @NotNull(message = "缺少票种") Long ticketTypeId,
            @NotNull(message = "缺少数量") @Min(value = 1, message = "数量必须大于 0") Integer quantity) {
    }

    /**
     * 折叠成「票种 → 数量」。同票种重复出现时数量累加（购物车同票种多行是合法形态）。
     *
     * @return 逐票种数量
     */
    public Map<Long, Integer> quantities() {
        Map<Long, Integer> map = new LinkedHashMap<>();
        if (items == null) {
            return map;
        }
        for (Item item : items) {
            if (item == null || item.ticketTypeId() == null || item.quantity() == null) {
                continue;
            }
            map.merge(item.ticketTypeId(), item.quantity(), Integer::sum);
        }
        return map;
    }
}
