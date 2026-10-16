package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.config.CommonProperties;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.crypto.SensitiveCrypto;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.error.CEventErrorCode;
import com.manzhan.domain.event.service.EventBrowseService;
import com.manzhan.domain.event.service.StockService;
import com.manzhan.domain.marketing.service.CouponDeductService;
import com.manzhan.domain.order.entity.CartItem;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.model.OrderCreateCommand;
import com.manzhan.domain.order.model.OrderCreateItem;
import com.manzhan.domain.order.model.OrderCreateView;
import com.manzhan.domain.order.model.OrderItemView;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.service.RealnameUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * C 端下单领域服务（API-C-013，TIC-009）—— <b>锁库存的核心链路</b>。
 *
 * <p>实现严格按 ARCHITECTURE-C-EXPANSION §D.2 时序图，六个阶段：
 * <pre>
 *  ① 幂等占位  X-Idempotency-Key（24h）→ 重复请求返回首次订单
 *  ② 前置校验  实名 / 封禁 / 活动 ON_SALE / 开售时间 / 场次 / 数量 / 限购 / 一人一票一证
 *  ③ Redis 预扣 逐票种 StockService#reserve（Lua 原子读-判-扣）
 *     └ 某项失败 → 释放已预扣项，抛 40303（部分成功不整单回滚，BR-BUY-012）
 *  ④ 事务落库   INSERT order + order_item，逐票种 StockService#lockDb（DB 条件更新）
 *     └ 影响行数 = 0 → 释放 Redis 预扣，抛 40302
 *  ⑤ 回填幂等键 写入首次订单号（24h）
 *  ⑥ 返回 PENDING_PAY + expireTime = now + 15min
 * </pre>
 *
 * <p><b>三个易错点的处置</b>：
 * <ol>
 *   <li><b>Redis 预扣与 DB 锁库的一致性</b>：预扣成功但 DB 失败时，
 *       {@link #releaseReserved} 通过 {@code afterCompletion} 钩子执行 ——
 *       <b>必须在事务提交/回滚之后再动 Redis</b>。若在事务内释放，一旦事务回滚，
 *       其他请求可能已经基于「已归还」的余量完成预扣，随即又被本次事务的锁库扣走，
 *       形成短暂超卖窗口。</li>
 *   <li><b>限购累计口径</b>（BR-BUY-002 / BR-RN-008）：按
 *       <b>票种类别 × 场次</b>统计已持有的有效票数（<b>不是</b>按 ticket_type_id，
 *       也不是按订单）—— 与数据库唯一约束 {@code uk_ticket_identity}
 *       （{@code realname_id - session_id - ticket_category}）同口径，
 *       校验层与约束层必须一致，否则会出现「校验放行但约束拒绝」。</li>
 *   <li><b>实名校验</b>：实名必须<b>归属当前用户</b>且数量匹配；
 *       同一场次内同一实名不得重复出现（否则必然撞 {@code uk_ticket_identity}）。</li>
 * </ol>
 *
 * <p><b>幂等实现说明</b>：本类不直接依赖 api-c 的 {@code IdempotencySupport}
 * （领域层不得反向依赖 Web 层横切组件），而是暴露
 * {@link #findIdempotentOrder(Long, String)} 与 {@link #bindIdempotentOrder} 供 Controller 组合；
 * 同时保留 {@link #create} 的纯领域签名，使本服务也可被定时任务 / 运营后台复用。
 */
@Service
public class OrderCreateService {

    private static final Logger log = LoggerFactory.getLogger(OrderCreateService.class);

    /** 订单号前缀：MZ + yyyyMMdd */
    private static final String ORDER_NO_PREFIX = "MZ";

    /** 订单号日期部分格式 */
    private static final String ORDER_NO_DATE_PATTERN = "yyyyMMdd";

    /** 订单号随机部分长度 */
    private static final int ORDER_NO_RANDOM_LENGTH = 8;

    /** 用户备注长度上限（{@code order.user_remark VARCHAR(255)}） */
    private static final int USER_REMARK_MAX_LENGTH = 255;

    /** 联系人名长度上限（{@code order.contact_name VARCHAR(64)}） */
    private static final int CONTACT_NAME_MAX_LENGTH = 64;

    /** 手机号格式（11 位、1 开头） */
    private static final java.util.regex.Pattern PHONE_PATTERN =
            java.util.regex.Pattern.compile("^1[3-9]\\d{9}$");

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketMapper ticketMapper;
    private final EventBrowseService eventBrowseService;
    private final StockService stockService;
    private final RealnameUserService realnameUserService;
    private final CartService cartService;
    private final OrderRealnameBindingStore realnameBindingStore;
    private final CommonProperties properties;
    private final CouponDeductService couponDeductService;

    public OrderCreateService(OrderMapper orderMapper,
                              OrderItemMapper orderItemMapper,
                              TicketMapper ticketMapper,
                              EventBrowseService eventBrowseService,
                              StockService stockService,
                              RealnameUserService realnameUserService,
                              CartService cartService,
                              OrderRealnameBindingStore realnameBindingStore,
                              CommonProperties properties,
                              CouponDeductService couponDeductService) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketMapper = ticketMapper;
        this.eventBrowseService = eventBrowseService;
        this.stockService = stockService;
        this.realnameUserService = realnameUserService;
        this.cartService = cartService;
        this.realnameBindingStore = realnameBindingStore;
        this.properties = properties;
        this.couponDeductService = couponDeductService;
    }

    // ==================== API-C-013 创建订单 ====================

    /**
     * 创建订单（立即购买 / 购物车结算）。
     *
     * @param userId  下单用户（Controller 从 JWT 解析后传入；领域层不读 SecurityContextHolder）
     * @param command 下单命令
     * @return 下单结果（PENDING_PAY）
     * @throws BizException 40110（未实名）/ 40211（限购）/ 40212（每单上限）/ 40213（场次）/
     *                      40214（入场人实名）/ 40215（封禁）/ 40218（一证一票）/
     *                      40302（库存不足）/ 40303（部分库存不足）/ 410xx（活动与票种状态）/
     *                      411xx（优惠券，BR-COUPON-001~006）
     */
    @Transactional(rollbackFor = Exception.class)
    public OrderCreateView create(Long userId, OrderCreateCommand command) {
        // ---------- 阶段 ②：前置校验 ----------
        Event event = requireOnSaleEvent(command.eventId());
        NormalizedItems items = normalizeItems(userId, command);
        if (items.items().isEmpty()) {
            throw new BizException(CEventErrorCode.CART_ALL_INVALID);
        }

        int totalQuantity = items.items().stream()
                .mapToInt(i -> i.quantity() == null ? 0 : i.quantity()).sum();
        int maxItems = properties.getC().getOrder().getMaxItems();
        if (totalQuantity > maxItems) {
            throw new BizException(COrderErrorCode.LIMIT_PER_ORDER_EXCEEDED,
                    maxItems);
        }

        // 明细校验：票种可售、开售窗口、场次匹配、数量与实名绑定
        List<PreparedItem> prepared = new ArrayList<>(items.items().size());
        for (OrderCreateItem item : items.items()) {
            prepared.add(prepare(userId, event, item));
        }

        // 逐票种小计（优惠券适用范围 / 门槛按票种口径计算，BR-COUPON-004/005）
        java.util.Map<Long, Long> ticketTypeSubtotals = new java.util.LinkedHashMap<>();
        for (PreparedItem item : prepared) {
            long subtotal = item.ticketType().getPrice() * item.quantity();
            ticketTypeSubtotals.merge(item.ticketType().getId(), subtotal, Long::sum);
        }

        // 优惠券试算（BR-COUPON-001~006，只读不落库）：放在 Redis 预扣**之前** ——
        // 无效券直接拒绝，不白占库存；真正核销在订单落库后（claim），同一事务内。
        CouponDeductService.Deduction couponDeduction =
                couponDeductService.preview(userId, command.couponGrantId(), event.getId(),
                        ticketTypeSubtotals);

        // ---------- 阶段 ③：Redis 逐票种预扣 ----------
        List<PreparedItem> reserved = new ArrayList<>(prepared.size());
        List<PreparedItem> stockFailed = new ArrayList<>();
        for (PreparedItem item : prepared) {
            if (stockService.reserve(item.ticketType().getId(), item.quantity())) {
                reserved.add(item);
            } else {
                stockFailed.add(item);
            }
        }
        if (!stockFailed.isEmpty()) {
            // 部分库存不足：释放本单已预扣项，整体报错（BR-BUY-012「不整单回滚」是指
            // 「不把已成功的部分也变成失败」，最终仍要求用户重新提交剩余项）
            releaseReserved(reserved, null);
            String names = String.join("、", stockFailed.stream()
                    .map(i -> i.ticketType().getName()).toList());
            if (reserved.isEmpty()) {
                // 全部预扣失败 → 库存不足（40302），更准确
                throw new BizException(CEventErrorCode.STOCK_NOT_ENOUGH);
            }
            throw new BizException(CEventErrorCode.STOCK_PARTIAL_REMOVED, names);
        }

        // ---------- 阶段 ④：事务落库 ----------
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusMinutes(
                properties.getC().getOrder().getPayTimeoutMinutes());

        Order order = new Order();
        order.setOrderNo(generateOrderNo());
        order.setUserId(userId);
        order.setEventId(event.getId());
        order.setStatus(Order.STATUS_PENDING_PAY);
        order.setPaidAmount(0L);
        order.setRefundedAmount(0L);
        order.setTicketCount(0);
        order.setItemCount(totalQuantity);
        order.setSource(OrderSource.MINIAPP);
        order.setExpireTime(expireTime);
        order.setContactName(normalizeContactName(command.contactName()));
        order.setContactPhoneMask(SensitiveCrypto.maskPhone(command.contactPhone()));
        order.setUserRemark(normalizeRemark(command.userRemark()));
        order.setCreatedBy(userId);
        order.setUpdatedBy(userId);

        long totalAmount = ticketTypeSubtotals.values().stream()
                .mapToLong(Long::longValue).sum();
        long discountAmount = couponDeduction == null ? 0L : couponDeduction.discountAmount();

        order.setTotalAmount(totalAmount);
        order.setDiscountAmount(discountAmount);
        order.setPayAmount(totalAmount - discountAmount);
        orderMapper.insert(order);
        couponDeductService.claim(userId, couponDeduction, order.getId());

        List<OrderItemView> itemViews = new ArrayList<>(reserved.size());
        for (PreparedItem item : reserved) {
            // ★ DB 锁库：影响行数 = 0 即并发失败，必须回滚 Redis 预扣
            boolean locked = stockService.lockDb(item.ticketType().getId(), item.quantity());
            if (!locked) {
                releaseReserved(reserved, order.getId());
                throw new BizException(CEventErrorCode.STOCK_NOT_ENOUGH);
            }
            OrderItem orderItem = new OrderItem();
            orderItem.setOrderId(order.getId());
            orderItem.setOrderNo(order.getOrderNo());
            orderItem.setUserId(userId);
            orderItem.setEventId(event.getId());
            orderItem.setSessionId(item.sessionId());
            orderItem.setTicketTypeId(item.ticketType().getId());
            orderItem.setTicketTypeName(item.ticketType().getName());
            orderItem.setSessionName(item.sessionName());
            orderItem.setTicketCategory(item.ticketType().getTicketCategory());
            orderItem.setUnitPrice(item.ticketType().getPrice());
            orderItem.setQuantity(item.quantity());
            orderItem.setTotalAmount(item.ticketType().getPrice() * item.quantity());
            orderItem.setTicketCount(0);
            orderItem.setRefundQuantity(0);
            orderItem.setEntryLimitSnapshot(item.ticketType().getEntryLimit());
            orderItem.setCreatedBy(userId);
            orderItem.setUpdatedBy(userId);
            orderItemMapper.insert(orderItem);

            itemViews.add(new OrderItemView(orderItem.getId(), orderItem.getTicketTypeId(),
                    orderItem.getTicketTypeName(), orderItem.getSessionId(),
                    orderItem.getSessionName(), orderItem.getTicketCategory(),
                    orderItem.getUnitPrice(), orderItem.getQuantity(),
                    orderItem.getTotalAmount(), 0, 0,
                    orderItem.getEntryLimitSnapshot()));

            // 实名 last_used_at 更新（便于用户判断哪条实名常用）
            for (Long realnameId : item.realnameIds()) {
                realnameUserService.touchLastUsed(realnameId);
            }
        }

        // 暂存「票种 → 出票顺序上的实名序列」：order_item 不存实名（实名只落票级），
        // 支付回调出票时靠它还原每张票绑谁。必须在订单落库后立刻写，
        // 否则用户付了钱才发现无法出票（详见 OrderRealnameBindingStore 类注释）
        java.util.Map<Long, List<Long>> realnameBindings = new java.util.LinkedHashMap<>();
        for (PreparedItem item : reserved) {
            realnameBindings.merge(item.ticketType().getId(), item.realnameIds(), (a, b) -> {
                List<Long> merged = new ArrayList<>(a);
                merged.addAll(b);
                return merged;
            });
        }
        realnameBindingStore.save(order.getId(), realnameBindings);

        // 购物车结算：清掉已结算明细
        if (OrderCreateCommand.SOURCE_CART.equals(command.source())
                && !items.cartItemIds().isEmpty()) {
            cartService.removeItems(userId, items.cartItemIds());
        }

        log.info("下单成功：orderId={}, orderNo={}, userId={}, items={}, payAmount={}",
                order.getId(), order.getOrderNo(), userId, itemViews.size(), order.getPayAmount());

        return new OrderCreateView(order.getId(), order.getOrderNo(), order.getStatus(),
                order.getTotalAmount(), order.getDiscountAmount(), order.getPayAmount(),
                totalQuantity, expireTime, itemViews);
    }

    // ==================== 幂等辅助（供 Controller 组合） ====================

    /**
     * 幂等查询：按用户 + 键找回首次订单号。
     *
     * <p>返回 {@code null} 表示首次请求；返回订单号表示重复提交，
     * 由 Controller 查订单详情原样返回（<b>不重复锁库存</b>，契约 API-C-013 幂等约定）。
     *
     * <p>本方法不直接访问 Redis —— 幂等键的读写属 api-c 的 {@code IdempotencySupport}
     * （{@code c:idem:order:{userId}:{key}}，TTL 24h）职责，Controller 拿到订单号后
     * 调本服务取详情即可，避免领域层依赖 Web 层组件。
     *
     * @param orderNo 首次下单返回的订单号；无则 null
     */
    public OrderCreateView findIdempotentOrder(Long userId, String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            return null;
        }
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderNo, orderNo)
                .eq(Order::getUserId, userId)
                .last("LIMIT 1"));
        if (order == null) {
            return null;
        }
        List<OrderItem> items = orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>().eq(OrderItem::getOrderId, order.getId()));
        List<OrderItemView> views = items.stream()
                .map(i -> new OrderItemView(i.getId(), i.getTicketTypeId(), i.getTicketTypeName(),
                        i.getSessionId(), i.getSessionName(), i.getTicketCategory(),
                        i.getUnitPrice() == null ? 0L : i.getUnitPrice(),
                        i.getQuantity() == null ? 0 : i.getQuantity(),
                        i.getTotalAmount() == null ? 0L : i.getTotalAmount(),
                        i.getTicketCount() == null ? 0 : i.getTicketCount(),
                        i.getRefundQuantity() == null ? 0 : i.getRefundQuantity(),
                        i.getEntryLimitSnapshot()))
                .toList();
        return new OrderCreateView(order.getId(), order.getOrderNo(), order.getStatus(),
                order.getTotalAmount() == null ? 0L : order.getTotalAmount(),
                order.getDiscountAmount() == null ? 0L : order.getDiscountAmount(),
                order.getPayAmount() == null ? 0L : order.getPayAmount(),
                order.getItemCount() == null ? 0 : order.getItemCount(),
                order.getExpireTime(), views);
    }

    // ==================== 内部：校验与准备 ====================

    /** 活动必须 ON_SALE、未结束（BR-BUY-007）。 */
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

    /**
     * 归一化后的下单明细（值对象）。
     *
     * @param items       待下单明细
     * @param cartItemIds 本次结算涉及的购物车明细 id（下单成功后据此清理；DIRECT 来源为空列表）
     */
    private record NormalizedItems(List<OrderCreateItem> items, List<Long> cartItemIds) {
    }

    /**
     * 归一化下单明细：购物车来源展开为「已勾选有效项 + 实名绑定」。
     *
     * <p>购物车项本身没有 {@code realnameIds}（加购阶段不绑实名，契约明示），
     * 因此购物车结算的真实实名由前端在结算页二次提交后由 {@code command.items()} 携带，
     * 本方法按 {@code ticketTypeId + sessionId} 匹配回填；匹配不上的购物车项被剔除
     * （等价于 BR-BUY-012 的「自动移除」）。
     */
    private NormalizedItems normalizeItems(Long userId, OrderCreateCommand command) {
        if (command == null || command.eventId() == null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "缺少活动信息");
        }
        boolean fromCart = OrderCreateCommand.SOURCE_CART.equals(command.source());
        if (!fromCart && !OrderCreateCommand.SOURCE_DIRECT.equals(command.source())
                && command.source() != null) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "下单来源取值非法");
        }

        if (!fromCart) {
            if (command.items() == null || command.items().isEmpty()) {
                throw new BizException(CommonErrorCode.PARAM_ERROR, "请选择要购买的门票");
            }
            // 单活动校验（BR-BUY-013）：order 只有 event_id 一列，
            // 但明细跨活动会让「订单仅属单活动」的语义在票券层面破裂，
            // 故在逐项prepare 时以「票种 event_id 必须等于命令 eventId」强制拦截
            return new NormalizedItems(List.copyOf(command.items()), List.of());
        }

        List<CartItem> cartItems = cartService.selectedValidItems(userId, command.eventId());
        if (cartItems.isEmpty()) {
            return new NormalizedItems(List.of(), List.of());
        }
        List<OrderCreateItem> provided = command.items() == null ? List.of() : command.items();
        List<OrderCreateItem> merged = new ArrayList<>(cartItems.size());
        List<Long> consumedCartItemIds = new ArrayList<>(cartItems.size());
        for (CartItem cartItem : cartItems) {
            OrderCreateItem match = null;
            for (OrderCreateItem candidate : provided) {
                if (candidate.ticketTypeId() != null
                        && candidate.ticketTypeId().equals(cartItem.getTicketTypeId())
                        && java.util.Objects.equals(candidate.sessionId(), cartItem.getSessionId())) {
                    match = candidate;
                    break;
                }
            }
            // 购物车结算必须带实名绑定（BR-BUY-014），缺失则该项不参与本次下单
            if (match == null || match.realnameIds() == null || match.realnameIds().isEmpty()) {
                continue;
            }
            merged.add(new OrderCreateItem(cartItem.getTicketTypeId(), cartItem.getSessionId(),
                    cartItem.getQuantity(), match.realnameIds()));
            consumedCartItemIds.add(cartItem.getId());
        }
        return new NormalizedItems(merged, consumedCartItemIds);
    }

    /**
     * 校验并准备单个明细项（票种可售 / 开售窗口 / 场次 / 数量 / 实名 / 限购）。
     *
     * @throws BizException 41001/41003（开售）/ 40213（场次）/ 40212（每单上限）/
     *                      40214（实名缺漏）/ 40211（限购）/ 40218（一证一票）
     */
    private PreparedItem prepare(Long userId, Event event, OrderCreateItem item) {
        TicketType ticketType = eventBrowseService.requireTicketType(item.ticketTypeId());
        if (!event.getId().equals(ticketType.getEventId())) {
            throw new BizException(CEventErrorCode.MULTI_EVENT_ORDER);
        }
        if (TicketType.STATUS_OFF_SHELF.equals(ticketType.getStatus())
                || TicketType.STATUS_SOLD_OUT.equals(ticketType.getStatus())) {
            throw new BizException(CEventErrorCode.SALE_ENDED);
        }
        LocalDateTime now = LocalDateTime.now();
        if (ticketType.getSaleStartTime() != null && ticketType.getSaleStartTime().isAfter(now)) {
            throw new BizException(CEventErrorCode.NOT_ON_SALE_YET, ticketType.getSaleStartTime());
        }
        if (ticketType.getSaleEndTime() != null && ticketType.getSaleEndTime().isBefore(now)) {
            throw new BizException(CEventErrorCode.SALE_ENDED);
        }

        Long sessionId = resolveSessionId(ticketType, item.sessionId());
        String sessionName = eventBrowseService.sessionNameOf(sessionId);

        int quantity = item.quantity() == null ? 0 : item.quantity();
        int limitPerOrder = ticketType.getLimitPerOrder() == null ? 6 : ticketType.getLimitPerOrder();
        if (quantity <= 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "购票数量必须大于 0");
        }
        if (quantity > limitPerOrder) {
            throw new BizException(COrderErrorCode.LIMIT_PER_ORDER_EXCEEDED, limitPerOrder);
        }

        // 实名绑定：一票一证（BR-BUY-014）
        List<Long> realnameIds = resolveRealnames(userId, item.realnameIds(), quantity, sessionId);
        checkLimitPerIdcard(userId, realnameIds, ticketType, sessionId);

        return new PreparedItem(ticketType, sessionId, sessionName, quantity, realnameIds);
    }

    /**
     * 场次一致性（BR-BUY-008）。
     *
     * <p>按天购票（{@code session_id} 非空 / {@code SINGLE_SESSION}）必须传场次，
     * 且必须与票种绑定的场次一致；全场通用票（{@code EVENT_WIDE}）忽略传入的场次。
     */
    private Long resolveSessionId(TicketType ticketType, Long sessionId) {
        boolean dayBased = ticketType.getSessionId() != null
                || TicketType.BIND_SINGLE_SESSION.equals(ticketType.getSessionBindType());
        if (!dayBased) {
            return null;
        }
        if (sessionId == null) {
            throw new BizException(COrderErrorCode.SESSION_REQUIRED);
        }
        if (ticketType.getSessionId() != null && !ticketType.getSessionId().equals(sessionId)) {
            throw new BizException(COrderErrorCode.SESSION_NOT_MATCH);
        }
        // 场次必须属该活动且启用
        eventBrowseService.requireSession(ticketType.getEventId(), sessionId);
        return sessionId;
    }

    /**
     * 校验入场人实名列表。
     *
     * <p>四道关：
     * <ol>
     *   <li>长度必须等于数量（BR-BUY-014，一人一票一证）；</li>
     *   <li>每个实名必须<b>归属当前用户</b>（否则可替他人购票占位）；</li>
     *   <li>同一订单内不得重复（否则必然撞 {@code uk_ticket_identity}）；</li>
     *   <li>实名必须存在（归属校验已覆盖）。</li>
     * </ol>
     */
    private List<Long> resolveRealnames(Long userId, List<Long> realnameIds, int quantity, Long sessionId) {
        if (realnameIds == null || realnameIds.isEmpty()) {
            throw new BizException(COrderErrorCode.REALNAME_MISSING);
        }
        if (realnameIds.size() != quantity) {
            throw new BizException(COrderErrorCode.REALNAME_MISSING);
        }
        Set<Long> distinct = new HashSet<>();
        for (Long realnameId : realnameIds) {
            if (realnameId == null) {
                throw new BizException(COrderErrorCode.REALNAME_MISSING);
            }
            if (!distinct.add(realnameId)) {
                // 同一订单内同一实名重复 —— 提示文案对齐「一证一票」语义
                throw new BizException(COrderErrorCode.DUPLICATE_IDENTITY);
            }
            Realname realname = realnameUserService.requireOwned(userId, realnameId);
            if (realname == null) {
                throw new BizException(com.manzhan.domain.user.error.CUserErrorCode.REALNAME_NOT_FOUND);
            }
        }
        return List.copyOf(distinct);
    }

    /**
     * 按身份证限购校验（BR-BUY-002 / BR-RN-008）。
     *
     * <p><b>统计口径 = 证件 × 场次 × 票种类别</b>：查 {@code ticket} 中该实名在同场次、
     * 同 {@code ticket_category} 下仍处于占用态（{@code UNUSED / USED / TRANSFERRING /
     * TRANSFERRED}）的票数 —— 与 {@code dedup_key} 生成列口径<b>严格一致</b>。
     *
     * <p>该口径下 {@code limit_per_idcard = 1} 即「一证一票」，与
     * {@code uk_ticket_identity} 唯一约束互为双保险。
     */
    private void checkLimitPerIdcard(Long userId, List<Long> realnameIds, TicketType ticketType,
                                     Long sessionId) {
        int limit = ticketType.getLimitPerIdcard() == null ? 1 : ticketType.getLimitPerIdcard();
        if (limit <= 0) {
            return;
        }
        String category = ticketType.getTicketCategory();
        for (Long realnameId : realnameIds) {
            LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<Ticket>()
                    .eq(Ticket::getRealnameId, realnameId)
                    .eq(Ticket::getEventId, ticketType.getEventId())
                    .eq(Ticket::getTicketCategory, category)
                    .in(Ticket::getStatus, Ticket.STATUS_UNUSED, Ticket.STATUS_USED,
                            Ticket.STATUS_TRANSFERRING, Ticket.STATUS_TRANSFERRED);
            if (sessionId == null) {
                wrapper.isNull(Ticket::getSessionId);
            } else {
                wrapper.eq(Ticket::getSessionId, sessionId);
            }
            Long used = ticketMapper.selectCount(wrapper);
            long already = used == null ? 0L : used;
            if (already + 1L > limit) {
                throw new BizException(COrderErrorCode.LIMIT_PER_IDCARD_EXCEEDED, limit);
            }
        }
    }

    /**
     * 释放已完成的 Redis 预扣。
     *
     * <p><b>关键：必须在事务结束之后执行</b>。若当前处于事务中，则注册
     * {@code afterCompletion} 钩子；若已无事务（如预扣阶段失败、事务尚未开启）则立即执行。
     *
     * <p>理由：预扣与释放都只改 Redis，不参与 DB 事务。若在事务中间释放，
     * 其他请求可能已基于归还后的余量完成预扣并随后锁库成功，
     * 而本次事务又回滚 —— 净效果是 Redis 少扣了别人的量，表现为「超卖」。
     * 延后到事务边界之后执行，Redis 与 DB 的偏差窗口被压到最小，
     * 最坏情况由 {@code stock-reconcile} 对账修正。
     *
     * @param reserved 已预扣成功的明细项
     * @param orderId  关联订单（可为 null；为 null 时 source 记 SYSTEM）
     */
    private void releaseReserved(List<PreparedItem> reserved, Long orderId) {
        if (reserved == null || reserved.isEmpty()) {
            return;
        }
        Runnable release = () -> {
            for (PreparedItem item : reserved) {
                try {
                    stockService.release(item.ticketType().getId(), item.quantity(), orderId,
                            "下单失败回滚预扣");
                } catch (RuntimeException ex) {
                    // 回滚失败不抛：此时事务已结束，抛出只会把原始业务错误替换掉，
                    // 且 Redis 与 DB 的偏差可由对账任务修正
                    log.error("回滚 Redis 预扣失败，待对账修正：ticketTypeId={}, qty={}",
                            item.ticketType().getId(), item.quantity(), ex);
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    release.run();
                }
            });
        } else {
            release.run();
        }
    }

    // ==================== 内部：值对象与工具 ====================

    /**
     * 已通过校验的明细项（值对象，承载预扣与落库所需的全部快照）。
     *
     * @param ticketType  票种实体
     * @param sessionId   归一化后的场次 id（通用票为 null）
     * @param sessionName 场次名快照
     * @param quantity    数量
     * @param realnameIds 入场人实名 id（长度 == quantity）
     */
    private record PreparedItem(TicketType ticketType,
                                Long sessionId,
                                String sessionName,
                                int quantity,
                                List<Long> realnameIds) {
    }

    /**
     * 生成订单号：{@code MZ + yyyyMMdd + 8 位随机}。
     *
     * <p>{@code uk_order_no} 唯一索引兜底；随机部分用 {@link ThreadLocalRandom}
     * 而非 {@code UUID}，因为订单号会作为微信商户订单号出网，长度与字符集要可控。
     */
    private String generateOrderNo() {
        String date = java.time.LocalDate.now()
                .format(java.time.format.DateTimeFormatter.ofPattern(ORDER_NO_DATE_PATTERN));
        StringBuilder sb = new StringBuilder(ORDER_NO_PREFIX).append(date);
        for (int i = 0; i < ORDER_NO_RANDOM_LENGTH; i++) {
            sb.append(ThreadLocalRandom.current().nextInt(10));
        }
        return sb.toString();
    }

    private String normalizeContactName(String contactName) {
        if (contactName == null || contactName.isBlank()) {
            return null;
        }
        String trimmed = contactName.trim();
        return trimmed.length() > CONTACT_NAME_MAX_LENGTH
                ? trimmed.substring(0, CONTACT_NAME_MAX_LENGTH) : trimmed;
    }

    private String normalizeRemark(String userRemark) {
        if (userRemark == null || userRemark.isBlank()) {
            return null;
        }
        String trimmed = userRemark.trim();
        return trimmed.length() > USER_REMARK_MAX_LENGTH
                ? trimmed.substring(0, USER_REMARK_MAX_LENGTH) : trimmed;
    }

    /** 手机号格式校验（供 Controller 在进入本服务前做早期拒绝，减少无效事务）。 */
    public static boolean validPhone(String phone) {
        return phone != null && PHONE_PATTERN.matcher(phone.trim()).matches();
    }

    /** 订单来源常量。 */
    public static final class OrderSource {
        /** 微信小程序 */
        public static final String MINIAPP = "MINIAPP";

        private OrderSource() {
        }
    }
}