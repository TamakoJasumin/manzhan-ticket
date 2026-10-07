package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 购物车明细（表 {@code cart_item}，唯一写入方：C 端）。
 *
 * <p><b>唯一键口径</b>：{@code uk_cart_item(cart_id, ticket_type_id, session_id, deleted)}。
 * 因此同一「票种 + 场次」重复加购走<b>数量累加</b>而非新增行（契约 API-C-009 幂等约定），
 * 且累加后仍需按 {@code ticket_type.limit_per_order} 校验总量。
 *
 * <p><b>{@code priceSnapshot} 单位为「分」</b>：加入购物车那一刻的单价快照，
 * 与 {@code ticket_type.price} 脱钩；列表返回时前端据此比对 {@code priceChanged} 提示改价。
 *
 * <p>{@code status} 仅两值（{@link #STATUS_VALID} / {@link #STATUS_INVALID}），
 * 失效判定<b>每次列表实时重算</b>（票种停售 / 售罄 / 场次停用），不依赖历史标记。
 */
@Getter
@Setter
@TableName("cart_item")
public class CartItem extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 购物车 cart.id */
    private Long cartId;

    /** 用户 user.id（冗余，便于越权校验免回表） */
    private Long userId;

    /** 活动 event.id */
    private Long eventId;

    /** 场次 event_session.id（通用票为空） */
    private Long sessionId;

    /** 票种 ticket_type.id */
    private Long ticketTypeId;

    /** 数量（1 ~ ticket_type.limit_per_order） */
    private Integer quantity;

    /** 是否勾选结算：0 否 / 1 是 */
    private Boolean selected;

    /** 加入购物车时的单价快照，单位「分」 */
    private Long priceSnapshot;

    /** 明细状态：VALID 有效 / INVALID 已失效 */
    private String status;

    /** 失效原因（C 端置灰展示文案） */
    private String invalidReason;

    // ==================== 状态常量 ====================

    public static final String STATUS_VALID = "VALID";
    public static final String STATUS_INVALID = "INVALID";
}