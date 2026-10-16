package com.manzhan.api.miniapp.dto.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * API-C-013 创建订单请求体。
 *
 * <p><b>{@code items} 标了 {@code @NotEmpty} 但契约允许购物车结算时为空</b>
 * （「{@code source = CART} 时为空则结算全部勾选项」）。二者看似冲突，实则：
 * <b>真正提交下单时必须有明细</b> —— 购物车为空时由领域层抛 41011
 * 「所选票种均已失效」。前端应显式提交勾选项，让「空数组」在契约层就被拒，
 * 而不是依赖后端去猜「你是不是想结算全部」。
 *
 * <p>{@code contactPhone} 用 {@code @Pattern} 限定 11 位手机号：
 * 服务端<b>只存脱敏值</b>，若不做格式校验，脏数据会让客服联系不上用户。
 *
 * @param source       DIRECT 立即购买 / CART 购物车结算
 * @param eventId      活动 ID（单订单仅一个活动）
 * @param items        明细数组
 * @param contactName  联系人（非实名，≤ 64）
 * @param contactPhone 联系电话（脱敏存储）
 * @param userRemark   用户备注（≤ 255）
 * @param couponGrantId 使用的优惠券发放记录 ID（可空；归属 / 状态 / 有效期 / 范围 / 门槛校验，41101~41105）
 */
public record OrderCreateRequest(
        @NotNull(message = "缺少下单来源") String source,
        @NotNull(message = "缺少活动") Long eventId,
        @NotEmpty(message = "请选择要购买的门票") List<@Valid OrderCreateItem> items,
        @Size(max = 64, message = "联系人长度不得超过 64") String contactName,
        @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "联系电话格式不正确")
        String contactPhone,
        @Size(max = 255, message = "备注长度不得超过 255") String userRemark,
        Long couponGrantId) {

    /** 下单来源：立即购买。 */
    public static final String SOURCE_DIRECT = "DIRECT";

    /** 下单来源：购物车结算。 */
    public static final String SOURCE_CART = "CART";
}
