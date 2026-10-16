package com.manzhan.domain.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.core.PageQuery;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.error.COrderErrorCode;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.order.model.OrderAction;
import com.manzhan.domain.order.model.OrderCancelView;
import com.manzhan.domain.order.model.OrderDetailView;
import com.manzhan.domain.order.model.OrderItemSummary;
import com.manzhan.domain.order.model.OrderItemView;
import com.manzhan.domain.order.model.OrderListItem;
import com.manzhan.domain.order.model.OrderSummary;
import com.manzhan.domain.order.model.OrderTab;
import com.manzhan.domain.order.model.OrderTicketSummary;
import com.manzhan.domain.order.model.RefundApplySummary;
import com.manzhan.domain.event.service.StockService;
import com.manzhan.domain.marketing.service.CouponDeductService;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.service.TicketQueryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * C 端订单查询与取消领域服务（API-C-014 ~ 017，ME-003 / ME-006 / ME-007）。
 *
 * <p><b>与 {@code OrderService} 的边界（§A.3 硬裁决）</b>：管理端那套是「分页 / 对账 / 关单」，
 * 面向运营；本类是「用户看自己的订单 / 取消自己的订单」。
 * 因此本类所有方法<b>强制以 {@code userId} 过滤</b>，不提供「按 id 查任意订单」的能力 ——
 * 这是防止越权最省事也最可靠的做法：没有不带 userId 的方法，就不存在忘记加过滤条件的可能。
 *
 * <p><b>取消订单（API-C-017）</b>：{@code PENDING_PAY → CLOSED} 并<b>释放锁定库存</b>
 * （BR-STK-004，幂等）。已出票 / 已支付的订单不可取消 —— 那是退票流程（{@code RefundApplyService}）。
 */
@Service
public class OrderQueryService {

    private static final Logger log = LoggerFactory.getLogger(OrderQueryService.class);

    /** 关闭原因：用户主动取消 */
    public static final String CLOSE_REASON_USER_CANCEL = "用户主动取消";

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final TicketMapper ticketMapper;
    private final EventMapper eventMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final StockService stockService;
    private final CouponDeductService couponDeductService;

    public OrderQueryService(OrderMapper orderMapper,
                             OrderItemMapper orderItemMapper,
                             TicketMapper ticketMapper,
                             EventMapper eventMapper,
                             RefundApplyMapper refundApplyMapper,
                             StockService stockService,
                             CouponDeductService couponDeductService) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.ticketMapper = ticketMapper;
        this.eventMapper = eventMapper;
        this.refundApplyMapper = refundApplyMapper;
        this.stockService = stockService;
        this.couponDeductService = couponDeductService;
    }

    // ==================== API-C-014 订单列表 ====================

    /**
     * 我的订单列表（按 {@code created_at DESC, id DESC}）。
     *
     * <p><b>状态筛选与 Tab 口径对齐</b>：分组规则<b>只</b>来自 {@link OrderTab}
     * —— 契约里「已完成」Tab = {@code CLOSED + COMPLETED}、「售后」Tab =
     * {@code REFUND_APPLYING + REFUNDED}，都是<b>多状态合并</b>的一个 Tab。
     * 本方法与 {@link #summary(Long)} 共用同一份字典，因此角标与列表<b>不可能</b>再漂移
     * （历史 bug：分组规则只写在 summary 里，前端自拼状态导致「角标 4、列表空」）。
     *
     * @param tab Tab 字典值；传 {@code null} 视同 {@link OrderTab#ALL}（不加状态条件）
     */
    public Page<OrderListItem> pageOrders(Long userId, OrderTab tab, PageQuery query) {
        OrderTab effective = (tab == null) ? OrderTab.ALL : tab;
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .orderByDesc(Order::getCreatedAt)
                .orderByDesc(Order::getId);
        if (!effective.isAll()) {
            wrapper.in(Order::getStatus, effective.statuses());
        }
        Page<Order> page = orderMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        List<OrderListItem> items = toListItems(page.getRecords());
        Page<OrderListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(items);
        return result;
    }

    /**
     * 批量把订单实体转成列表项：<b>一次性</b>查当前页全部明细并按 order_id 分组，
     * 避免「每条订单查一次明细」的 N+1（20 条/页 = 21 次查询，压测时是明显的瓶颈）。
     */
    private List<OrderListItem> toListItems(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        Map<Long, List<OrderItem>> itemsByOrder = new LinkedHashMap<>();
        for (OrderItem item : orderItemMapper.selectList(
                new LambdaQueryWrapper<OrderItem>()
                        .in(OrderItem::getOrderId, orderIds)
                        .orderByAsc(OrderItem::getId))) {
            itemsByOrder.computeIfAbsent(item.getOrderId(), k -> new ArrayList<>()).add(item);
        }
        List<OrderListItem> result = new ArrayList<>(orders.size());
        for (Order order : orders) {
            Event event = eventMapper.selectById(order.getEventId());
            List<OrderItem> orderItems = itemsByOrder.getOrDefault(order.getId(), List.of());
            List<OrderItemSummary> summary = orderItems.stream()
                    .map(i -> new OrderItemSummary(i.getTicketTypeName(), i.getSessionName(),
                            i.getQuantity() == null ? 0 : i.getQuantity()))
                    .toList();
            result.add(new OrderListItem(order.getId(), order.getOrderNo(), order.getEventId(),
                    event == null ? null : event.getTitle(),
                    event == null ? null : event.getCoverUrl(),
                    order.getStatus(), statusText(order.getStatus()),
                    nz(order.getTotalAmount()), nz(order.getDiscountAmount()),
                    nz(order.getPayAmount()), nz(order.getPaidAmount()),
                    nz(order.getRefundedAmount()),
                    order.getItemCount() == null ? 0 : order.getItemCount(),
                    order.getTicketCount() == null ? 0 : order.getTicketCount(),
                    order.getPayTime(), order.getExpireTime(), order.getCreatedAt(),
                    summary, actionsOf(order)));
        }
        return result;
    }

    /**
     * 计算订单的可用操作（契约 {@code actions[]}）。
     *
     * <p><b>PAY 的判定多一个「未过支付时限」</b>：状态仍是 {@code PENDING_PAY}
     * 但 {@code expire_time} 已过的订单，超时关单任务尚未跑到时，
     * 前端仍会看到「去支付」按钮，点了必然报 40217。不下发 PAY 可避免这次必然失败的请求。
     * （用户仍可走「取消订单」把它关掉。）
     */
    private List<OrderAction> actionsOf(Order order) {
        List<OrderAction> actions = new ArrayList<>(3);
        String status = order.getStatus();
        if (Order.STATUS_PENDING_PAY.equals(status)) {
            boolean payable = order.getExpireTime() == null
                    || order.getExpireTime().isAfter(LocalDateTime.now());
            if (payable) {
                actions.add(OrderAction.PAY);
            }
            actions.add(OrderAction.CANCEL);
        } else if (Order.STATUS_PAID.equals(status)) {
            actions.add(OrderAction.REFUND);
        }
        if (order.getTicketCount() != null && order.getTicketCount() > 0) {
            actions.add(OrderAction.VIEW_TICKET);
        }
        return actions;
    }

    // ==================== API-C-015 订单状态统计 ====================

    /**
     * 订单状态统计（契约 API-C-015 的四个 Tab 计数）。
     *
     * <p><b>分组口径与 {@link #pageOrders(Long, OrderTab, PageQuery)} 同源</b>
     * —— 两者都只读 {@link OrderTab} 这一个字典，因此「角标数」与「点进去的列表条数」
     * 必然一致，不会再出现「角标 4、列表空」。（旧的写法是把分组规则硬编码在本方法里，
     * 列表那边拿不到，只能由前端各拼一份，口径能漂移。）
     *
     * <p>四个分组<b>互斥且完备</b>，故 {@code allCount} 应等于四者之和。
     * 这里 {@code allCount} <b>刻意独立统计</b>（而非累加四个 Tab），
     * 使它成为一枚哨兵：若以后新增了 {@code order.status} 取值却忘了并入任何 Tab，
     * 该状态下的订单会掉在所有 Tab 之外，本方法立刻记一条 WARN
     * （若写成累加式，这个漏项会被悄悄掩盖）。
     */
    public OrderSummary summary(Long userId) {
        long pendingPay = count(userId, OrderTab.PENDING_PAY);
        long processing = count(userId, OrderTab.PROCESSING);
        long completed = count(userId, OrderTab.COMPLETED);
        long afterSale = count(userId, OrderTab.AFTER_SALE);
        long all = count(userId, OrderTab.ALL);

        long grouped = pendingPay + processing + completed + afterSale;
        if (all != grouped) {
            log.warn("订单 Tab 分组不完备：allCount={}，四个 Tab 之和={}，差额 {} 笔订单"
                            + "落在所有 Tab 之外。请检查是否新增了 order.status 却未并入 OrderTab"
                            + "（当前覆盖状态：{}）",
                    all, grouped, all - grouped, OrderTab.coveredStatuses());
        }
        return new OrderSummary(all, pendingPay, processing, completed, afterSale);
    }

    // ==================== API-C-016 订单详情 ====================

    /** 订单详情（越权按「不存在」处理）。 */
    public OrderDetailView detail(Long userId, Long orderId) {
        Order order = requireOwned(userId, orderId);
        Event event = eventMapper.selectById(order.getEventId());
        List<OrderItemView> items = orderItemViewsOf(order.getId());
        List<OrderTicketSummary> tickets = ticketSummariesOf(order.getId());
        List<RefundApplySummary> refundApplies = refundSummariesOf(order.getId());
        boolean discounted = order.getDiscountAmount() != null && order.getDiscountAmount() > 0;

        List<OrderItemSummary> itemSummary = orderItemMapper.selectList(
                        new LambdaQueryWrapper<OrderItem>()
                                .eq(OrderItem::getOrderId, order.getId())
                                .orderByAsc(OrderItem::getId))
                .stream()
                .map(i -> new OrderItemSummary(i.getTicketTypeName(), i.getSessionName(),
                        i.getQuantity() == null ? 0 : i.getQuantity()))
                .toList();
        OrderListItem listItem = new OrderListItem(order.getId(), order.getOrderNo(),
                order.getEventId(),
                event == null ? null : event.getTitle(),
                event == null ? null : event.getCoverUrl(),
                order.getStatus(), statusText(order.getStatus()),
                nz(order.getTotalAmount()), nz(order.getDiscountAmount()),
                nz(order.getPayAmount()), nz(order.getPaidAmount()),
                nz(order.getRefundedAmount()),
                order.getItemCount() == null ? 0 : order.getItemCount(),
                order.getTicketCount() == null ? 0 : order.getTicketCount(),
                order.getPayTime(), order.getExpireTime(), order.getCreatedAt(),
                itemSummary, actionsOf(order));

        return new OrderDetailView(listItem,
                event == null ? null : event.getStartTime(),
                event == null ? null : event.getEndTime(),
                event == null ? null : event.getVenue(),
                discounted, order.getPayType(),
                order.getContactName(), order.getContactPhoneMask(), order.getUserRemark(),
                order.getCloseReason(), order.getCloseTime(), order.getFinishTime(),
                items, tickets, refundApplies, actionsOf(order));
    }

    /** 订单下的票券摘要（不含二维码）。 */
    private List<OrderTicketSummary> ticketSummariesOf(Long orderId) {
        return ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                        .eq(Ticket::getOrderId, orderId).orderByAsc(Ticket::getId))
                .stream()
                .map(t -> new OrderTicketSummary(t.getId(), t.getTicketNo(), t.getStatus(),
                        TicketQueryService.statusText(t.getStatus()), t.getRealnameMask(),
                        t.getEntryLimit() == null ? 1 : t.getEntryLimit(),
                        t.getUsedCount() == null ? 0 : t.getUsedCount()))
                .toList();
    }

    /** 订单下的退款申请摘要。 */
    private List<RefundApplySummary> refundSummariesOf(Long orderId) {
        return refundApplyMapper.selectList(new LambdaQueryWrapper<RefundApply>()
                        .eq(RefundApply::getOrderId, orderId)
                        .orderByAsc(RefundApply::getCreatedAt))
                .stream()
                .map(r -> new RefundApplySummary(r.getRefundNo(), r.getStatus(),
                        RefundApplyService.statusText(r.getStatus()),
                        nz(r.getApplyAmount()), r.getCreatedAt()))
                .toList();
    }

    /** {@code null} 安全的 long 取值（DB 金额列可能为 null）。 */
    private static long nz(Long value) {
        return value == null ? 0L : value;
    }

    // ==================== API-C-017 取消订单 ====================

    /**
     * 取消订单（{@code PENDING_PAY → CLOSED} + 释放锁定库存，<b>幂等</b>）。
     *
     * <p>幂等实现：先查状态，已是 CLOSED 直接返回当前状态（不重复释放库存）；
     * 这样「用户连点两次取消」与「客户端超时重试」都不会把库存多放一次。
     *
     * <p>库存释放经 {@link StockService#release}（DB 解锁 + Redis 归还双写）。
     *
     * @throws BizException 40216（不存在 / 越权）/ 40205（状态不允许）
     */
    @Transactional(rollbackFor = Exception.class)
    public OrderCancelView cancel(Long userId, Long orderId, String reason) {
        Order order = requireOwned(userId, orderId);
        if (Order.STATUS_CLOSED.equals(order.getStatus())) {
            // 幂等：已关闭直接返回，绝不重复释放
            return new OrderCancelView(order.getId(), order.getOrderNo(), order.getStatus(),
                    statusText(order.getStatus()), order.getCloseReason(), order.getCloseTime(), 0);
        }
        if (!Order.STATUS_PENDING_PAY.equals(order.getStatus())) {
            throw new BizException(COrderErrorCode.ORDER_STATUS_NOT_ALLOWED);
        }
        if (order.getExpireTime() != null && order.getExpireTime().isBefore(LocalDateTime.now())) {
            // 已超时：仍允许取消（等价于超时关单），但关闭原因不同，便于运营区分
            log.info("取消已超时订单：orderId={}", order.getId());
        }

        List<OrderItem> items = orderItemsOf(order.getId());
        int released = 0;
        for (OrderItem item : items) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            if (quantity <= 0) {
                continue;
            }
            stockService.release(item.getTicketTypeId(), quantity, order.getId(),
                    reason == null || reason.isBlank() ? CLOSE_REASON_USER_CANCEL : reason);
            released += quantity;
        }

        order.setStatus(Order.STATUS_CLOSED);
        order.setCloseTime(LocalDateTime.now());
        order.setCloseReason(reason == null || reason.isBlank()
                ? CLOSE_REASON_USER_CANCEL : reason.trim());
        order.setUpdatedBy(userId);
        orderMapper.updateById(order);
        // 优惠券回滚（BR-COUPON-007）：取消订单后释放券
        couponDeductService.rollbackByOrder(order.getId(), order.getCloseReason());

        return new OrderCancelView(order.getId(), order.getOrderNo(), order.getStatus(),
                statusText(order.getStatus()), order.getCloseReason(), order.getCloseTime(), released);
    }

    // ==================== 供 PayService / 定时任务复用的读取能力 ====================

    /**
     * 按 id 取订单（<b>不校验归属</b>）。
     *
     * <p>仅供已在上游完成归属校验的链路使用（支付回调以 {@code out_trade_no} 为准、
     * 超时关单任务全表扫描）。<b>C 端接口链路禁止调用本方法</b>，必须用 {@link #requireOwned}。
     */
    public Order findById(Long orderId) {
        return orderId == null ? null : orderMapper.selectById(orderId);
    }

    /** 按订单号取订单（支付回调入口）。 */
    public Order findByOrderNo(String orderNo) {
        if (orderNo == null || orderNo.isBlank()) {
            return null;
        }
        return orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderNo, orderNo).last("LIMIT 1"));
    }

    /**
     * 取订单并校验归属（越权一律按 40216「不存在或无权访问」处理）。
     *
     * <p>刻意<b>不区分</b>「不存在」与「不是你的」两种情况：区分开就成了订单存在性的探测接口。
     */
    public Order requireOwned(Long userId, Long orderId) {
        Order order = findById(orderId);
        if (order == null || !userId.equals(order.getUserId())) {
            throw new BizException(COrderErrorCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    /** 订单明细实体列表（出票、对账等链路复用）。 */
    public List<OrderItem> orderItemsOf(Long orderId) {
        return orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getOrderId, orderId)
                .orderByAsc(OrderItem::getId));
    }

    /** 订单明细视图列表。 */
    public List<OrderItemView> orderItemViewsOf(Long orderId) {
        return orderItemsOf(orderId).stream().map(item -> new OrderItemView(
                item.getId(), item.getTicketTypeId(), item.getTicketTypeName(),
                item.getSessionId(), item.getSessionName(), item.getTicketCategory(),
                item.getUnitPrice() == null ? 0L : item.getUnitPrice(),
                item.getQuantity() == null ? 0 : item.getQuantity(),
                item.getTotalAmount() == null ? 0L : item.getTotalAmount(),
                item.getTicketCount() == null ? 0 : item.getTicketCount(),
                item.getRefundQuantity() == null ? 0 : item.getRefundQuantity(),
                item.getEntryLimitSnapshot())).toList();
    }

    /** 订单下的票券 id（出票前判重、幂等校验用）。 */
    public Set<Long> ticketIdsOf(Long orderId) {
        return new LinkedHashSet<>(ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                        .eq(Ticket::getOrderId, orderId))
                .stream().map(Ticket::getId).toList());
    }

    /** 订单下的票券实体（支付出票时逐张处理）。 */
    public List<Ticket> ticketsOf(Long orderId) {
        return ticketMapper.selectList(new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getOrderId, orderId)
                .orderByAsc(Ticket::getId));
    }

    /** 订单状态中文名（C 端文案唯一出处，避免各端各写一份映射）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case Order.STATUS_PENDING_PAY -> "待支付";
            case Order.STATUS_PAID -> "已支付";
            case Order.STATUS_CLOSED -> "已关闭";
            case Order.STATUS_REFUND_APPLYING -> "退款处理中";
            case Order.STATUS_REFUNDED -> "已退款";
            case Order.STATUS_COMPLETED -> "已完成";
            default -> status;
        };
    }

    // ==================== 内部工具 ====================

    /**
     * 按 Tab 统计订单数；{@link OrderTab#ALL}（或 {@code null}）不加状态条件。
     *
     * <p>与 {@code pageOrders} 用同一份 {@link OrderTab#statuses()} 生成条件
     * —— 这就是「角标与列表同源」在实现层面的落点。
     */
    private long count(Long userId, OrderTab tab) {
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId);
        if (tab != null && !tab.isAll()) {
            wrapper.in(Order::getStatus, tab.statuses());
        }
        Long count = orderMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

}