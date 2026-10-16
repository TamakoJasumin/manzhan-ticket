package com.manzhan.domain.order.model;

import java.util.List;

/**
 * 下单命令（API-C-013）。
 *
 * <p><b>{@code source = CART}</b> 时 {@link #items()} 可为空，语义是「结算购物车全部勾选项」，
 * 由 {@code OrderCreateService} 调 {@code CartService#selectedValidItems} 展开；
 * <b>{@code source = DIRECT}</b> 时必须显式传 {@code items}。
 *
 * @param source        下单来源：DIRECT 立即购买 / CART 购物车结算
 * @param eventId       活动 id（单订单仅一个活动，BR-BUY-013）
 * @param items         明细（DIRECT 必填；CART 可空）
 * @param contactName   联系人（非实名，可空）
 * @param contactPhone  联系电话（明文入参，服务端脱敏存储）
 * @param userRemark    用户备注
 * @param couponGrantId 使用的优惠券发放记录 ID（可空；BR-COUPON-001~006，每单限 1 张）
 */
public record OrderCreateCommand(
        String source,
        Long eventId,
        List<OrderCreateItem> items,
        String contactName,
        String contactPhone,
        String userRemark,
        Long couponGrantId) {

    /** 立即购买。 */
    public static final String SOURCE_DIRECT = "DIRECT";

    /** 购物车结算。 */
    public static final String SOURCE_CART = "CART";
}