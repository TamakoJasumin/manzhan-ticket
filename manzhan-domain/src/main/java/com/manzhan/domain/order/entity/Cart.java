package com.manzhan.domain.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.manzhan.domain.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 购物车（表 {@code cart}，唯一写入方：C 端）。
 *
 * <p><b>一用户一活动一车</b>：{@code uk_cart_user_event(user_id, event_id)} 唯一，
 * 加购时不存在则自动建车（契约 API-C-009 前置条件）。
 *
 * <p><b>三个计数字段的语义差异</b>（前端展示直接依赖，勿混淆）：
 * <ul>
 *   <li>{@code itemCount} —— 明细<b>行数</b>（一个票种 + 场次算一行）</li>
 *   <li>{@code totalQuantity} —— 票券总数量（含未勾选、含已失效）</li>
 *   <li>{@code selectedQuantity} —— 已勾选数量（结算用）</li>
 * </ul>
 *
 * <p>{@code selectedQuantity > 0 且明细全部 VALID} 是下单前置（BR-BUY-010）。
 */
@Getter
@Setter
@TableName("cart")
public class Cart extends BaseEntity {

    private static final long serialVersionUID = 1L;

    /** 用户 user.id */
    private Long userId;

    /** 所属活动 event.id（订单仅属单活动，购物车同理） */
    private Long eventId;

    /** 明细行数 */
    private Integer itemCount;

    /** 票券总数量（含未勾选） */
    private Integer totalQuantity;

    /** 已勾选数量（结算用） */
    private Integer selectedQuantity;
}