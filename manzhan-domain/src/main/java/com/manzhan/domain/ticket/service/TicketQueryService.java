package com.manzhan.domain.ticket.service;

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
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.model.TicketDetailView;
import com.manzhan.domain.ticket.model.TicketListItem;
import com.manzhan.domain.ticket.model.TicketSummaryView;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * C 端票券查询领域服务（API-C-020 / 021 / 022，ME-002 / ME-004 / ME-005）。
 *
 * <p><b>与 {@code TicketService} 的边界（§A.3 硬裁决）</b>：管理端那套是「补发 / 作废 /
 * 核销记录查询」，本类是「用户看自己的票」。本类<b>只读</b>，不提供补发 / 作废能力。
 *
 * <p><b>越权口径</b>：所有方法强制以 {@code userId} 过滤，违规一律 40216
 * 「票券不存在或无权访问」—— 不区分「不存在」与「不是你的」，避免票码存在性探测。
 *
 * <p><b>二维码不缓存</b>（契约 API-C-022 明示）：管理端补发让 {@code qr_version + 1}，
 * 缓存过的旧码会被核销端判为失效，用户体验上表现为「补发了但还是扫不出来」。
 *
 * <p><b>{@code qrAvailable} 判定</b>：{@code UNUSED} 且未在退款中（订单状态）
 * 且未在转让中 —— 三者任一不满足都不该让用户出示二维码。
 */
@Service
public class TicketQueryService {

    private final TicketMapper ticketMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final EventMapper eventMapper;

    public TicketQueryService(TicketMapper ticketMapper,
                              OrderMapper orderMapper,
                              OrderItemMapper orderItemMapper,
                              EventMapper eventMapper) {
        this.ticketMapper = ticketMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.eventMapper = eventMapper;
    }

    // ==================== API-C-020 票券列表 ====================

    /**
     * 我的票券列表（{@code created_at DESC, id DESC}）。
     *
     * @param status 状态筛选（null = 全部）
     * @param eventId 活动筛选（null = 全部）
     */
    public Page<TicketListItem> pageTickets(Long userId, String status, Long eventId,
                                            PageQuery query) {
        LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getUserId, userId)
                .orderByDesc(Ticket::getCreatedAt)
                .orderByDesc(Ticket::getId);
        if (status != null && !status.isBlank()) {
            wrapper.eq(Ticket::getStatus, status.trim());
        }
        if (eventId != null) {
            wrapper.eq(Ticket::getEventId, eventId);
        }
        Page<Ticket> page = ticketMapper.selectPage(
                Page.of(query.normalizedPageNum(), query.normalizedPageSize()), wrapper);
        Page<TicketListItem> result = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        result.setRecords(page.getRecords().stream().map(this::toListItem).toList());
        return result;
    }

    // ==================== API-C-021 票券状态统计 ====================

    /** 票券状态统计（六值 + usable 派生口径）。 */
    public TicketSummaryView summary(Long userId) {
        long all = count(userId, null);
        long unused = count(userId, Ticket.STATUS_UNUSED);
        long used = count(userId, Ticket.STATUS_USED);
        long expired = count(userId, Ticket.STATUS_EXPIRED);
        long transferring = count(userId, Ticket.STATUS_TRANSFERRING);
        long transferred = count(userId, Ticket.STATUS_TRANSFERRED);
        long voided = count(userId, Ticket.STATUS_VOIDED);
        return new TicketSummaryView(all, unused, used, expired, transferring, transferred,
                voided, Math.max(0L, unused - transferring));
    }

    // ==================== API-C-022 票券详情（含二维码） ====================

    /**
     * 票券详情。
     *
     * @throws BizException 40216（不存在 / 越权）
     */
    public TicketDetailView detail(Long userId, Long ticketId) {
        Ticket ticket = requireOwned(userId, ticketId);
        Order order = ticket.getOrderId() == null ? null : orderMapper.selectById(ticket.getOrderId());
        return new TicketDetailView(toListItem(ticket), ticket.getQrToken(),
                ticket.getQrVersion() == null ? 1 : ticket.getQrVersion(),
                ticket.getFirstVerifyTime(), ticket.getUsedAt(), ticket.getSource(),
                ticket.getTransferCount() == null ? 0 : ticket.getTransferCount(),
                ticket.getTransferId(), ticket.getOrderId(),
                order == null ? null : order.getOrderNo());
    }

    // ==================== 供转让 / 退款等链路复用的读取能力 ====================

    /** 票券实体（不校验归属；供已在上游完成校验的链路使用）。 */
    public Ticket findById(Long ticketId) {
        return ticketId == null ? null : ticketMapper.selectById(ticketId);
    }

    /** 取票券并校验归属（越权按 40216 处理）。 */
    public Ticket requireOwned(Long userId, Long ticketId) {
        Ticket ticket = findById(ticketId);
        if (ticket == null || !userId.equals(ticket.getUserId())) {
            throw new BizException(COrderErrorCode.ORDER_NOT_FOUND,
                    "票券不存在或无权访问");
        }
        return ticket;
    }

    /** 票券状态中文名（C 端文案唯一出处）。 */
    public static String statusText(String status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case Ticket.STATUS_UNUSED -> "待使用";
            case Ticket.STATUS_USED -> "已使用";
            case Ticket.STATUS_EXPIRED -> "已失效";
            case Ticket.STATUS_TRANSFERRING -> "转让中";
            case Ticket.STATUS_TRANSFERRED -> "已转让";
            case Ticket.STATUS_VOIDED -> "已作废";
            default -> status;
        };
    }

    /**
     * 入场次数展示文案。
     *
     * <p>{@code usedCount < entryLimit} 时展示「可入场 N 次」，用尽后展示「已入场 x/y 次」——
     * VIP 多次入场场景下这是用户最需要的信息。
     */
    public static String entryText(int usedCount, int entryLimit) {
        if (entryLimit <= 1) {
            return usedCount > 0 ? "已入场 1 次" : "可入场 1 次";
        }
        int remain = entryLimit - usedCount;
        return remain > 0 ? "可入场 " + remain + " 次" : "已入场 " + usedCount + "/" + entryLimit + " 次";
    }

    /**
     * 二维码当前是否可出示核销。
     *
     * <p>三条件：{@code UNUSED}（USED/EXPIRED/VOIDED/TRANSFERRED 均不可）、
     * 订单不在 {@code REFUND_APPLYING}、票不在转让中。
     */
    public boolean qrAvailable(Ticket ticket, Order order) {
        if (ticket == null || !Ticket.STATUS_UNUSED.equals(ticket.getStatus())) {
            return false;
        }
        if (ticket.getTransferId() != null || Ticket.STATUS_TRANSFERRING.equals(ticket.getStatus())) {
            return false;
        }
        return order == null || !Order.STATUS_REFUND_APPLYING.equals(order.getStatus());
    }

    // ==================== 内部 ====================

    private long count(Long userId, String status) {
        LambdaQueryWrapper<Ticket> wrapper = new LambdaQueryWrapper<Ticket>()
                .eq(Ticket::getUserId, userId);
        if (status != null) {
            wrapper.eq(Ticket::getStatus, status);
        }
        Long count = ticketMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    private TicketListItem toListItem(Ticket ticket) {
        Event event = eventMapper.selectById(ticket.getEventId());
        Order order = ticket.getOrderId() == null ? null : orderMapper.selectById(ticket.getOrderId());
        int entryLimit = ticket.getEntryLimit() == null ? 1 : ticket.getEntryLimit();
        int usedCount = ticket.getUsedCount() == null ? 0 : ticket.getUsedCount();
        return new TicketListItem(ticket.getId(), ticket.getTicketNo(), ticket.getEventId(),
                event == null ? null : event.getTitle(),
                event == null ? null : event.getCoverUrl(),
                event == null ? null : event.getStartTime(),
                event == null ? null : event.getEndTime(),
                event == null ? null : event.getVenue(),
                ticket.getSessionId(), ticket.getSessionName(), ticket.getTicketTypeName(),
                ticket.getTicketCategory(), ticket.getRealnameMask(),
                ticket.getStatus(), statusText(ticket.getStatus()),
                entryLimit, usedCount, entryText(usedCount, entryLimit),
                qrAvailable(ticket, order), ticket.getExpireTime(), ticket.getVoidReason(),
                unitPriceOf(ticket), ticket.getCreatedAt());
    }

    /**
     * 票券实付单价（分）。
     *
     * <p>取 {@code order_item.unit_price} 快照 —— 票种改价后已购票的展示价不应变化。
     * 取不到时退化为 0（不猜，避免展示错价）。
     */
    private long unitPriceOf(Ticket ticket) {
        if (ticket.getOrderItemId() == null) {
            return 0L;
        }
        OrderItem item = orderItemMapper.selectOne(new LambdaQueryWrapper<OrderItem>()
                .eq(OrderItem::getId, ticket.getOrderItemId()).last("LIMIT 1"));
        return item == null || item.getUnitPrice() == null ? 0L : item.getUnitPrice();
    }

    /** 供上层判断票券是否已过有效期（列表接口按当前时间重算，避免依赖定时任务）。 */
    public static boolean expiredNow(Ticket ticket, LocalDateTime now) {
        return ticket != null && ticket.getExpireTime() != null
                && ticket.getExpireTime().isBefore(now);
    }
}