package com.manzhan.domain.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.manzhan.domain.order.entity.Cart;

/**
 * Cart Mapper（表 {@code cart}）。
 *
 * <p>写入方仅 C 端（{@code CartService} / {@code OrderCreateService}）。
 */
public interface CartMapper extends BaseMapper<Cart> {
}