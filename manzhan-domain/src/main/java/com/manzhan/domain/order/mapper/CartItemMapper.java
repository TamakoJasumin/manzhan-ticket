package com.manzhan.domain.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.order.entity.CartItem;

/**
 * CartItem Mapper（表 {@code cart_item}）。
 *
 * <p>写入方仅 C 端（{@code CartService}）；下单成功后由 {@code OrderCreateService} 清理已结算明细。
 */
public interface CartItemMapper extends BaseMapper<CartItem> {
}