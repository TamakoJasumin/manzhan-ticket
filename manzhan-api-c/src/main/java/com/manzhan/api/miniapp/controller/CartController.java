package com.manzhan.api.miniapp.controller;

import com.manzhan.api.miniapp.dto.cart.CartAddRequest;
import com.manzhan.api.miniapp.dto.cart.CartItemVo;
import com.manzhan.api.miniapp.dto.cart.CartUpdateRequest;
import com.manzhan.api.miniapp.dto.cart.CartViewVo;
import com.manzhan.api.miniapp.dto.cart.CartVo;
import com.manzhan.api.miniapp.security.CSecurityUtils;
import com.manzhan.common.core.R;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.order.model.CartAddCommand;
import com.manzhan.domain.order.model.CartItemView;
import com.manzhan.domain.order.model.CartMutationView;
import com.manzhan.domain.order.model.CartView;
import com.manzhan.domain.order.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 购物车接口（契约 §5.3 API-C-009 ~ 012，需登录，<b>不要求实名</b>）。
 *
 * <p><b>加购不要求实名是契约明示的</b>（API-C-009「允许先囤」），
 * 故本类<b>不调用</b> {@code UserAccountService#requireRealnameVerified}。
 * 实名关卡在 {@code API-C-013 创建订单}。
 *
 * <p><b>失效项实时重算</b>（BR-BUY-011）：由 {@link CartService#list} 每次按票种当前状态 /
 * 库存 / 场次状态重算，本类不缓存 —— 运营停售后购物车里必须立刻置灰，
 * 否则用户会一直点到结算才失败。
 */
@RestController
@RequestMapping("/api/cart")
@Tag(name = "购物车", description = "加购 / 列表 / 改数量与勾选 / 删除（需登录，不要求实名）")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    /**
     * API-C-009：加入购物车。
     *
     * <p>同一「票种 + 场次」重复加购<b>数量累加</b>（唯一键命中），不新增行。
     */
    @PostMapping("/items")
    @Operation(summary = "加入购物车",
            description = "不要求实名，允许先囤；同一票种+场次重复加购数量累加；不加购即不锁库存")
    public R<CartVo> add(@Valid @RequestBody CartAddRequest request) {
        Long userId = CSecurityUtils.currentUserId();
        CartMutationView view = cartService.addItem(userId, new CartAddCommand(
                request.eventId(), request.ticketTypeId(), request.sessionId(),
                request.quantity()));
        return R.ok(toVo(view));
    }

    /**
     * API-C-010：购物车列表（一用户一活动一车）。
     *
     * @param eventId 活动 ID（必填；无车时返回空车而非 404）
     */
    @GetMapping
    @Operation(summary = "购物车列表",
            description = "失效项实时重算并置灰；selectedAmount 按当前单价计算；无车返回空车")
    public R<CartViewVo> list(@RequestParam Long eventId) {
        Long userId = CSecurityUtils.currentUserId();
        CartView view = cartService.list(userId, eventId);
        return R.ok(new CartViewVo(view.cartId(), view.eventId(), view.eventTitle(),
                view.itemCount(), view.totalQuantity(), view.selectedQuantity(),
                view.selectedAmount(), view.invalidCount(),
                view.items().stream().map(CartController::toItemVo).toList()));
    }

    /** API-C-011：修改数量 / 勾选状态。 */
    @PutMapping("/items/{id}")
    @Operation(summary = "修改购物车项",
            description = "数量 1..limit_per_order 且不超过可售库存；PUT 覆盖语义，天然幂等")
    public R<CartVo> update(@PathVariable Long id,
                            @Valid @RequestBody CartUpdateRequest request) {
        if (request.isEmpty()) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "数量与勾选状态至少传一个");
        }
        Long userId = CSecurityUtils.currentUserId();
        CartMutationView view = cartService.updateItem(userId, id,
                request.quantity(), request.selected());
        return R.ok(toVo(view));
    }

    /** API-C-012：删除购物车项（逻辑删除）。 */
    @DeleteMapping("/items/{id}")
    @Operation(summary = "删除购物车项",
            description = "逻辑删除；删除后返回该车最新的三个计数")
    public R<CartVo> remove(@PathVariable Long id) {
        Long userId = CSecurityUtils.currentUserId();
        return R.ok(toVo(cartService.removeItem(userId, id)));
    }

    // ==================== 转换 ====================

    private static CartVo toVo(CartMutationView v) {
        return new CartVo(v.cartId(), v.cartItemId(),
                v.itemCount(), v.totalQuantity(), v.selectedQuantity());
    }

    private static CartItemVo toItemVo(CartItemView v) {
        return new CartItemVo(v.cartItemId(), v.ticketTypeId(), v.ticketTypeName(),
                v.sessionId(), v.sessionName(), v.ticketCategory(),
                v.unitPrice(), v.priceSnapshot(), v.priceChanged(),
                v.quantity(), v.selected(), v.status(), v.invalidReason(),
                v.availableStock(), v.entryLimit(), v.limitPerOrder());
    }
}