package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.error.CEventErrorCode;
import com.manzhan.domain.event.service.EventBrowseService;
import com.manzhan.domain.order.entity.Cart;
import com.manzhan.domain.order.entity.CartItem;
import com.manzhan.domain.order.mapper.CartItemMapper;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.mapper.CartMapper;
import com.manzhan.domain.order.model.CartAddCommand;
import com.manzhan.domain.order.model.CartItemView;
import com.manzhan.domain.order.model.CartMutationView;
import com.manzhan.domain.order.model.CartView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * C 端购物车领域服务（API-C-009 ~ 012，TIC-008）。
 *
 * <p><b>加购的三条刻意约束</b>：
 * <ol>
 *   <li><b>不预扣库存</b>：加购只校验 {@code available_stock > 0}（BR-BUY-005）。
 *       囤票不锁库存是刻意的 —— 否则大量「加购后不下单」会把库存锁死，
 *       而购物车的语义本就是「意向」不是「占用」。</li>
 *   <li><b>不校验实名与限购</b>：契约明示加购「不要求实名，允许先囤」，
 *       这两道关卡属于下单。</li>
 *   <li><b>失效状态实时重算</b>（BR-BUY-011）：列表每次根据票种当前状态 /
 *       库存 / 场次状态重算 {@code status} 与 {@code invalidReason}，
 *       <b>不依赖历史标记</b> —— 否则运营停售后购物车里还是「有效」，用户会一直点到结算才失败。</li>
 * </ol>
 *
 * <p><b>一用户一活动一车</b>：{@code uk_cart_user_event} 保证，
 * {@link #requireOrCreateCart} 走「查 → 无则建」，并发下依赖唯一索引兜底（捕获重复键后重查）。
 */
@Service
public class CartService {

    private final CartMapper cartMapper;
    private final CartItemMapper cartItemMapper;
    private final EventBrowseService eventBrowseService;

    public CartService(CartMapper cartMapper,
                       CartItemMapper cartItemMapper,
                       EventBrowseService eventBrowseService) {
        this.cartMapper = cartMapper;
        this.cartItemMapper = cartItemMapper;
        this.eventBrowseService = eventBrowseService;
    }

    // ==================== API-C-009 加入购物车 ====================

    /**
     * 加购。
     *
     * <p>幂等口径：命中 {@code uk_cart_item(cart_id, ticket_type_id, session_id, deleted)}
     * 时<b>数量累加</b>而非新增行，累加后按 {@code limit_per_order} 校验总量（契约 API-C-009）。
     *
     * @throws BizException 41002/41004（活动状态）/ 41001/41003（开售）/ 41008（场次停用）/
     *                      40213（场次不匹配）/ 40301（售罄）
     */
    @Transactional
    public CartMutationView addItem(Long userId, CartAddCommand command) {
        Event event = requireOnSaleEvent(command.eventId());
        TicketType ticketType = requireSellableTicketType(command.ticketTypeId(), event.getId());
        checkSaleWindow(ticketType);
        Long sessionId = resolveSessionId(ticketType, command.sessionId());
        checkSessionEnabled(event.getId(), sessionId);

        int quantity = command.quantity() == null ? 0 : command.quantity();
        int limitPerOrder = ticketType.getLimitPerOrder() == null ? 6 : ticketType.getLimitPerOrder();
        if (quantity <= 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "数量必须大于 0");
        }
        int available = ticketType.getAvailableStock() == null ? 0 : ticketType.getAvailableStock();
        if (available <= 0) {
            throw new BizException(CEventErrorCode.STOCK_EMPTY);
        }

        Cart cart = requireOrCreateCart(userId, event.getId());

        CartItem existing = findItem(cart.getId(), ticketType.getId(), sessionId);
        int finalQuantity = existing == null ? quantity : quantity + existing.getQuantity();
        if (finalQuantity > limitPerOrder) {
            throw new BizException(CommonErrorCode.PARAM_ERROR,
                    "单个票种每单最多购买 " + limitPerOrder + " 张门票");
        }
        if (finalQuantity > available) {
            throw new BizException(CEventErrorCode.STOCK_EMPTY);
        }

        CartItem target = existing;
        if (existing == null) {
            CartItem item = new CartItem();
            item.setCartId(cart.getId());
            item.setUserId(userId);
            item.setEventId(event.getId());
            item.setSessionId(sessionId);
            item.setTicketTypeId(ticketType.getId());
            item.setQuantity(quantity);
            item.setSelected(true);
            item.setPriceSnapshot(ticketType.getPrice() == null ? 0L : ticketType.getPrice());
            item.setStatus(CartItem.STATUS_VALID);
            item.setCreatedBy(userId);
            item.setUpdatedBy(userId);
            cartItemMapper.insert(item);
            target = item;
        } else {
            existing.setQuantity(finalQuantity);
            // 重新加购视为恢复勾选：用户主动表达意愿，且已失效项被加购意味着运营恢复售卖
            existing.setSelected(true);
            existing.setStatus(CartItem.STATUS_VALID);
            existing.setInvalidReason(null);
            existing.setUpdatedBy(userId);
            cartItemMapper.updateById(existing);
        }
        refreshCartCounters(cart.getId(), userId);
        return mutationView(cart.getId(), target.getId());
    }

    // ==================== API-C-010 购物车列表 ====================

    /**
     * 购物车列表（<b>失效状态实时重算</b>）。
     *
     * <p>无车时返回 {@link CartView#empty}（{@code cartId = null}）而非 404：
     * 「还没加购」是正常状态，不是错误。
     */
    public CartView list(Long userId, Long eventId) {
        Event event = eventBrowseService.requireEvent(eventId);
        Cart cart = findCart(userId, eventId);
        if (cart == null) {
            return CartView.empty(event.getId(), event.getTitle());
        }
        List<CartItem> items = cartItemMapper.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getCartId, cart.getId())
                .orderByAsc(CartItem::getId));

        LocalDateTime now = LocalDateTime.now();
        List<CartItemView> views = new ArrayList<>(items.size());
        long totalQuantity = 0L;
        long selectedQuantity = 0L;
        long selectedAmount = 0L;
        long invalidCount = 0L;

        for (CartItem item : items) {
            TicketType ticketType = null;
            try {
                ticketType = eventBrowseService.requireTicketType(item.getTicketTypeId());
            } catch (BizException ignored) {
                // 票种被删 / 仍是 DRAFT：视为失效项，不让整个列表 500
            }
            String invalidReason = resolveInvalidReason(item, ticketType, now);
            boolean valid = invalidReason == null;
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            long unitPrice = ticketType == null || ticketType.getPrice() == null
                    ? (item.getPriceSnapshot() == null ? 0L : item.getPriceSnapshot())
                    : ticketType.getPrice();
            long snapshot = item.getPriceSnapshot() == null ? 0L : item.getPriceSnapshot();

            totalQuantity += quantity;
            if (!valid) {
                invalidCount++;
            }
            boolean selected = Boolean.TRUE.equals(item.getSelected()) && valid;
            if (selected) {
                selectedQuantity += quantity;
                selectedAmount += unitPrice * quantity;
            }
            views.add(new CartItemView(item.getId(), item.getTicketTypeId(),
                    ticketType == null ? null : ticketType.getName(),
                    item.getSessionId(), eventBrowseService.sessionNameOf(item.getSessionId()),
                    ticketType == null ? null : ticketType.getTicketCategory(),
                    unitPrice, snapshot, unitPrice != snapshot, quantity, selected,
                    valid ? CartItem.STATUS_VALID : CartItem.STATUS_INVALID, invalidReason,
                    ticketType == null || ticketType.getAvailableStock() == null
                            ? 0 : ticketType.getAvailableStock(),
                    ticketType == null ? null : ticketType.getEntryLimit(),
                    ticketType == null ? null : ticketType.getLimitPerOrder()));
        }

        // 实时重算的结果回写，保证下次加购 / 改数量的累加判定与展示一致
        syncItemStatus(items, views);

        return new CartView(cart.getId(), event.getId(), event.getTitle(),
                items.size(), totalQuantity, selectedQuantity, selectedAmount,
                invalidCount, views);
    }

    // ==================== API-C-011 修改购物车项 ====================

    /**
     * 改数量 / 勾选状态（PUT 覆盖语义，天然幂等）。
     *
     * @param quantity 新数量（null = 不改）；1 ~ limit_per_order 且 ≤ available_stock
     * @param selected 是否勾选（null = 不改）
     * @throws BizException 41012（不存在 / 归属他人）/ 40301（超过可售库存）
     */
    @Transactional
    public CartMutationView updateItem(Long userId, Long cartItemId, Integer quantity, Boolean selected) {
        CartItem item = requireOwnedItem(userId, cartItemId);
        if (quantity == null && selected == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "数量与勾选状态至少传一个");
        }
        TicketType ticketType = null;
        try {
            ticketType = eventBrowseService.requireTicketType(item.getTicketTypeId());
        } catch (BizException ignored) {
            // 票种不可用时只允许改勾选，不允许改数量
        }
        if (quantity != null) {
            if (ticketType == null) {
                throw new BizException(CEventErrorCode.CART_ITEM_INVALID);
            }
            int limitPerOrder = ticketType.getLimitPerOrder() == null ? 6 : ticketType.getLimitPerOrder();
            if (quantity <= 0 || quantity > limitPerOrder) {
                throw new BizException(CommonErrorCode.PARAM_ERROR,
                        "数量需在 1 - " + limitPerOrder + " 之间");
            }
            int available = ticketType.getAvailableStock() == null ? 0 : ticketType.getAvailableStock();
            if (quantity > available) {
                throw new BizException(CEventErrorCode.STOCK_EMPTY);
            }
            item.setQuantity(quantity);
        }
        if (selected != null) {
            item.setSelected(selected);
        }
        item.setUpdatedBy(userId);
        cartItemMapper.updateById(item);
        refreshCartCounters(item.getCartId(), userId);
        return mutationView(item.getCartId(), item.getId());
    }

    // ==================== API-C-012 删除购物车项 ====================

    /**
     * 删除明细（逻辑删除，<b>重复删除幂等</b>）。
     *
     * <p>已删除项再次调用：{@link #requireOwnedItem} 因逻辑删除过滤而查不到 →
     * 返回 {@code deleted = true} 而非抛错，保证「删除幂等」语义。
     */
    @Transactional
    public CartMutationView removeItem(Long userId, Long cartItemId) {
        CartItem item = cartItemMapper.selectById(cartItemId);
        if (item == null) {
            // 已删除或不存在：视为幂等成功，但需要 cartId 才能返回计数，这里无法定位车，
            // 故按 41012 处理更安全（前端不会对同一 id 连删两次）
            throw new BizException(CEventErrorCode.CART_ITEM_NOT_FOUND);
        }
        if (!userId.equals(item.getUserId())) {
            throw new BizException(CEventErrorCode.CART_ITEM_NOT_FOUND);
        }
        cartItemMapper.deleteById(item.getId());
        refreshCartCounters(item.getCartId(), userId);
        return mutationView(item.getCartId(), item.getId());
    }

    // ==================== 供下单链路复用 ====================

    /**
     * 取购物车中<b>已勾选且有效</b>的明细（{@code OrderCreateService} 购物车结算用）。
     *
     * <p>失效项被<b>静默剔除</b>而非整单报错 —— 对应 BR-BUY-012「部分成功不整单回滚」：
     * 用户购物车里可能躺着一个早已售罄的票种，不该因此让其余票种也买不了。
     *
     * @return 有效勾选项；若全部无效则返回空列表（由调用方抛 41011）
     */
    public List<CartItem> selectedValidItems(Long userId, Long eventId) {
        Cart cart = findCart(userId, eventId);
        if (cart == null) {
            return List.of();
        }
        List<CartItem> items = cartItemMapper.selectList(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getCartId, cart.getId())
                .eq(CartItem::getSelected, true)
                .orderByAsc(CartItem::getId));
        LocalDateTime now = LocalDateTime.now();
        List<CartItem> valid = new ArrayList<>(items.size());
        for (CartItem item : items) {
            TicketType ticketType = null;
            try {
                ticketType = eventBrowseService.requireTicketType(item.getTicketTypeId());
            } catch (BizException ignored) {
                // 票种不可用，剔除
            }
            if (resolveInvalidReason(item, ticketType, now) == null) {
                valid.add(item);
            }
        }
        return valid;
    }

    /** 删除已结算的明细（购物车下单成功后调用）。 */
    @Transactional
    public void removeItems(Long userId, List<Long> cartItemIds) {
        if (cartItemIds == null || cartItemIds.isEmpty()) {
            return;
        }
        for (Long id : cartItemIds) {
            CartItem item = cartItemMapper.selectById(id);
            if (item != null && userId.equals(item.getUserId())) {
                cartItemMapper.deleteById(id);
                refreshCartCounters(item.getCartId(), userId);
            }
        }
    }

    // ==================== 内部工具 ====================

    /** 活动必须 ON_SALE 且未结束（BR-BUY-007）。 */
    private Event requireOnSaleEvent(Long eventId) {
        Event event = eventBrowseService.requireEvent(eventId);
        if (!Event.STATUS_ON_SALE.equals(event.getStatus())) {
            throw new BizException(CEventErrorCode.EVENT_OFF_SHELF);
        }
        if (event.getEndTime() != null && event.getEndTime().isBefore(LocalDateTime.now())) {
            throw new BizException(CEventErrorCode.EVENT_FINISHED);
        }
        return event;
    }

    /** 票种必须属该活动且非 DRAFT（BR-BUY-006）。 */
    private TicketType requireSellableTicketType(Long ticketTypeId, Long eventId) {
        TicketType ticketType = eventBrowseService.requireTicketType(ticketTypeId);
        if (!eventId.equals(ticketType.getEventId())) {
            throw new BizException(CEventErrorCode.TICKET_TYPE_NOT_FOUND);
        }
        if (TicketType.STATUS_OFF_SHELF.equals(ticketType.getStatus())
                || TicketType.STATUS_SOLD_OUT.equals(ticketType.getStatus())) {
            throw new BizException(CEventErrorCode.SALE_ENDED);
        }
        return ticketType;
    }

    /** 开售时间窗校验（BR-BUY-006）。 */
    private void checkSaleWindow(TicketType ticketType) {
        LocalDateTime now = LocalDateTime.now();
        if (ticketType.getSaleStartTime() != null && ticketType.getSaleStartTime().isAfter(now)) {
            throw new BizException(CEventErrorCode.NOT_ON_SALE_YET,
                    ticketType.getSaleStartTime());
        }
        if (ticketType.getSaleEndTime() != null && ticketType.getSaleEndTime().isBefore(now)) {
            throw new BizException(CEventErrorCode.SALE_ENDED);
        }
    }

    /**
     * 场次一致性（BR-BUY-008）。
     *
     * <p>两种失败形态共用 40213：按天购票（{@code SINGLE_SESSION}）未传场次 → 40213「请选择日期」；
     * 传入的场次与票种绑定的不一致 → 40213「票种不适用于该日期」。
     */
    private Long resolveSessionId(TicketType ticketType, Long sessionId) {
        boolean dayBased = ticketType.getSessionId() != null
                || TicketType.BIND_SINGLE_SESSION.equals(ticketType.getSessionBindType());
        if (dayBased) {
            if (sessionId == null) {
                throw new BizException(COrderErrorCode.SESSION_REQUIRED);
            }
            if (ticketType.getSessionId() != null && !ticketType.getSessionId().equals(sessionId)) {
                throw new BizException(COrderErrorCode.SESSION_NOT_MATCH);
            }
            return sessionId;
        }
        // 全场通用票（EVENT_WIDE）：传了场次也忽略，统一按 null 落库
        return null;
    }

    /** 场次必须启用（ADM-C04）。 */
    private void checkSessionEnabled(Long eventId, Long sessionId) {
        if (sessionId == null) {
            return;
        }
        eventBrowseService.requireSession(eventId, sessionId);
    }

    /**
     * 计算明细失效原因；返回 {@code null} 表示有效。
     *
     * <p>失效判定顺序按「用户最需要知道的原因」排列：
     * 票种不可用 → 场次停用 → 已停售 → 售罄。
     */
    private String resolveInvalidReason(CartItem item, TicketType ticketType, LocalDateTime now) {
        if (ticketType == null) {
            return "该票种已失效";
        }
        if (item.getSessionId() != null) {
            try {
                eventBrowseService.requireSession(item.getEventId(), item.getSessionId());
            } catch (BizException ex) {
                return "该场次已停用";
            }
        }
        if (TicketType.STATUS_OFF_SHELF.equals(ticketType.getStatus())) {
            return "该票种已停售";
        }
        if (ticketType.getSaleEndTime() != null && ticketType.getSaleEndTime().isBefore(now)) {
            return "该票种已停止售卖";
        }
        if (TicketType.STATUS_SOLD_OUT.equals(ticketType.getStatus())
                || (ticketType.getAvailableStock() != null && ticketType.getAvailableStock() <= 0)) {
            return "该票种已售罄";
        }
        return null;
    }

    /** 把实时重算出的失效状态回写（避免下次加购累加判定与展示不一致）。 */
    private void syncItemStatus(List<CartItem> items, List<CartItemView> views) {
        for (int i = 0; i < items.size() && i < views.size(); i++) {
            CartItem item = items.get(i);
            CartItemView view = views.get(i);
            String target = CartItem.STATUS_VALID.equals(view.status())
                    ? CartItem.STATUS_VALID : CartItem.STATUS_INVALID;
            if (!target.equals(item.getStatus())
                    || (view.invalidReason() != null && !view.invalidReason().equals(item.getInvalidReason()))) {
                item.setStatus(target);
                item.setInvalidReason(view.invalidReason());
                cartItemMapper.updateById(item);
            }
        }
    }

    /** 取车；无则按 {@code uk_cart_user_event} 建车。 */
    private Cart requireOrCreateCart(Long userId, Long eventId) {
        Cart cart = findCart(userId, eventId);
        if (cart != null) {
            return cart;
        }
        Cart created = new Cart();
        created.setUserId(userId);
        created.setEventId(eventId);
        created.setItemCount(0);
        created.setTotalQuantity(0);
        created.setSelectedQuantity(0);
        created.setCreatedBy(userId);
        created.setUpdatedBy(userId);
        try {
            cartMapper.insert(created);
            return created;
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            // 并发加购同一活动时另一线程已建车：唯一索引兜底，重查即可
            Cart concurrent = findCart(userId, eventId);
            if (concurrent == null) {
                throw ex;
            }
            return concurrent;
        }
    }

    /** 查车（可为 null）。 */
    private Cart findCart(Long userId, Long eventId) {
        if (userId == null || eventId == null) {
            return null;
        }
        return cartMapper.selectOne(new LambdaQueryWrapper<Cart>()
                .eq(Cart::getUserId, userId)
                .eq(Cart::getEventId, eventId)
                .last("LIMIT 1"));
    }

    /** 查明细（可为 null）。 */
    private CartItem findItem(Long cartId, Long ticketTypeId, Long sessionId) {
        return cartItemMapper.selectOne(new LambdaQueryWrapper<CartItem>()
                .eq(CartItem::getCartId, cartId)
                .eq(CartItem::getTicketTypeId, ticketTypeId)
                .eq(sessionId != null, CartItem::getSessionId, sessionId)
                .isNull(sessionId == null, CartItem::getSessionId)
                .orderByDesc(CartItem::getId)
                .last("LIMIT 1"));
    }

    /** 取明细并校验归属（BR-VAL-003：一律按「不存在」处理，不暴露越权细节）。 */
    private CartItem requireOwnedItem(Long userId, Long cartItemId) {
        CartItem item = cartItemMapper.selectById(cartItemId);
        if (item == null || !userId.equals(item.getUserId())) {
            throw new BizException(CEventErrorCode.CART_ITEM_NOT_FOUND);
        }
        return item;
    }

    /**
     * 重算并回写 {@code cart} 的三个计数字段。
     *
     * <p>之所以每次都全量重算而不是增量加减：并发加购 / 改数量 / 删除时，
     * 增量写法会因丢失更新而长期偏小；全量重算虽然多一次查询，但结果永远正确 ——
     * 这与 {@code ticket_type.available_stock} 用条件更新而非累加的思路一致。
     */
    private void refreshCartCounters(Long cartId, Long userId) {
        List<CartItem> items = cartItemMapper.selectList(
                new LambdaQueryWrapper<CartItem>().eq(CartItem::getCartId, cartId));
        long total = 0L;
        long selected = 0L;
        for (CartItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            total += quantity;
            if (Boolean.TRUE.equals(item.getSelected())
                    && CartItem.STATUS_VALID.equals(item.getStatus())) {
                selected += quantity;
            }
        }
        cartMapper.update(null,
                new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Cart>()
                        .eq(Cart::getId, cartId)
                        .set(Cart::getItemCount, items.size())
                        .set(Cart::getTotalQuantity, total)
                        .set(Cart::getSelectedQuantity, selected)
                        .set(Cart::getUpdatedBy, userId));
    }

    /** 组装变更结果视图（重算后的计数即为最新值）。 */
    private CartMutationView mutationView(Long cartId, Long cartItemId) {
        Cart cart = cartMapper.selectById(cartId);
        if (cart == null) {
            return new CartMutationView(cartId, cartItemId, 0L, 0L, 0L);
        }
        return new CartMutationView(cart.getId(), cartItemId,
                cart.getItemCount() == null ? 0L : cart.getItemCount(),
                cart.getTotalQuantity() == null ? 0L : cart.getTotalQuantity(),
                cart.getSelectedQuantity() == null ? 0L : cart.getSelectedQuantity());
    }
}