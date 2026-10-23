package com.manzhan.api.miniapp.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.entity.EventSession;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.entity.OrderItem;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.entity.Realname;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.RealnameMapper;
import com.manzhan.domain.user.mapper.UserMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * {@code event-finish} / {@code order-completed-batch} 两个定时任务的测试夹具。
 *
 * <p>所有合成数据都落在专属 ID 段（{@link #BASE} 起，8.1e18 量级），
 * 与演示数据（3.0e18 量级）、{@code --seed-me} 数据（5e18）都不重叠，
 * 且测试整体 {@code @Transactional} 回滚 —— <b>对本地库零痕迹</b>。
 */
final class JobTestFixtures {

    private JobTestFixtures() {
    }

    /** 测试数据 ID 段起点（低于 Long.MAX ≈ 9.22e18，避开演示数据号段）。 */
    static final long BASE = 8100000000000000000L;

    /** 取一个现存用户（订单 {@code user_id} NOT NULL；不为测试单独造用户）。 */
    static Long anyUserId(UserMapper userMapper) {
        List<User> users = userMapper.selectList(
                new LambdaQueryWrapper<User>().last("LIMIT 1"));
        if (users.isEmpty()) {
            throw new IllegalStateException("user 表为空：请先执行 scripts/reseed_demo.ps1 灌入演示数据");
        }
        return users.get(0).getId();
    }

    /** 造一个 ON_SALE 且已过结束时间的合成活动（event-finish 的扫描目标）。 */
    static long createExpiredOnSaleEvent(EventMapper eventMapper, long id, LocalDateTime now) {
        Event event = new Event();
        event.setId(id);
        event.setTitle("【测试】到期活动-" + id);
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(Event.TYPE_TICKET);
        event.setStartTime(now.minusDays(1));
        event.setEndTime(now.minusHours(1));
        event.setStatus(Event.STATUS_ON_SALE);
        eventMapper.insert(event);
        return id;
    }

    /** 造一个已过结束时间但状态为 DRAFT 的合成活动（不应被 event-finish 触碰）。 */
    static long createExpiredDraftEvent(EventMapper eventMapper, long id, LocalDateTime now) {
        Event event = new Event();
        event.setId(id);
        event.setTitle("【测试】到期草稿-" + id);
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(Event.TYPE_TICKET);
        event.setStartTime(now.minusDays(1));
        event.setEndTime(now.minusHours(1));
        event.setStatus(Event.STATUS_DRAFT);
        eventMapper.insert(event);
        return id;
    }

    static long createSession(EventSessionMapper mapper, long id, long eventId) {
        EventSession session = new EventSession();
        session.setId(id);
        session.setEventId(eventId);
        session.setSessionName("【测试】场次");
        session.setSessionDate(LocalDate.now());
        session.setStartTime(LocalDateTime.now().minusHours(3));
        session.setEndTime(LocalDateTime.now().minusHours(1));
        session.setCheckinRule(EventSession.RULE_DATE_MATCH);
        session.setEntryLimitDefault(1);
        session.setStatus(EventSession.STATUS_ENABLED);
        mapper.insert(session);
        return id;
    }

    static long createTicketType(TicketTypeMapper mapper, long id, long eventId, Long sessionId) {
        TicketType ticketType = new TicketType();
        ticketType.setId(id);
        ticketType.setEventId(eventId);
        ticketType.setSessionId(sessionId);
        ticketType.setSessionBindType(sessionId == null ? "EVENT_WIDE" : "SINGLE_SESSION");
        ticketType.setName("【测试】票种");
        ticketType.setTicketCategory(TicketType.CATEGORY_NORMAL);
        ticketType.setPrice(100L);
        ticketType.setTotalStock(100);
        ticketType.setSoldStock(0);
        ticketType.setLockedStock(0);
        ticketType.setAvailableStock(100);
        ticketType.setEntryLimit(1);
        ticketType.setLimitPerOrder(6);
        ticketType.setLimitPerIdcard(1);
        ticketType.setLimitScope("PER_TICKET_TYPE");
        ticketType.setRefundRollbackStock(false);
        ticketType.setStatus("ON_SALE");
        mapper.insert(ticketType);
        return id;
    }

    /** 造一条合成实名（{@code uk_realname_user_id_card} 靠随机 hash 避让）。 */
    static long createRealname(RealnameMapper mapper, long id, Long userId) {
        Realname realname = new Realname();
        realname.setId(id);
        realname.setUserId(userId);
        realname.setRealNameCipher("cipher-" + id);
        realname.setRealNameMask("测*");
        realname.setIdType("ID_CARD");
        realname.setIdCardCipher("card-cipher-" + id);
        realname.setIdCardHash(UUID.randomUUID().toString().replace("-", ""));
        realname.setIdCardMask("110***********1234");
        realname.setVerifyStatus("VERIFIED");
        mapper.insert(realname);
        return id;
    }

    /** 造一条 PAID 订单（自带一个明细行；{@code ticketCount} 由调用方按实际票数传）。 */
    static long createPaidOrder(OrderMapper orderMapper, OrderItemMapper itemMapper,
                                long id, Long userId, long eventId, Long sessionId,
                                long ticketTypeId, int ticketCount) {
        String orderNo = "TEST" + id;
        Order order = new Order();
        order.setId(id);
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setEventId(eventId);
        order.setTotalAmount(100L * ticketCount);
        order.setDiscountAmount(0L);
        order.setPayAmount(100L * ticketCount);
        order.setPaidAmount(100L * ticketCount);
        order.setRefundedAmount(0L);
        order.setItemCount(ticketCount);
        order.setTicketCount(ticketCount);
        order.setStatus(Order.STATUS_PAID);
        order.setPayType("WXPAY");
        order.setPayTime(LocalDateTime.now().minusHours(2));
        order.setExpireTime(LocalDateTime.now().minusHours(3));
        order.setSource("MINIAPP");
        orderMapper.insert(order);

        OrderItem item = new OrderItem();
        item.setId(id + 1_000_000L);
        item.setOrderId(id);
        item.setOrderNo(orderNo);
        item.setUserId(userId);
        item.setEventId(eventId);
        item.setSessionId(sessionId);
        item.setTicketTypeId(ticketTypeId);
        item.setTicketTypeName("【测试】票种");
        item.setSessionName("【测试】场次");
        item.setTicketCategory(TicketType.CATEGORY_NORMAL);
        item.setUnitPrice(100L);
        item.setQuantity(ticketCount);
        item.setTotalAmount(100L * ticketCount);
        item.setTicketCount(ticketCount);
        item.setRefundQuantity(0);
        item.setEntryLimitSnapshot(1);
        itemMapper.insert(item);
        return id;
    }

    /** 造一张票（{@code ticketNo} 全局唯一；{@code dedup_key} 由数据库生成列算出，靠 realname 区分）。 */
    static long createTicket(TicketMapper mapper, long id, Long userId, long orderId, long orderItemId,
                             long eventId, Long sessionId, long ticketTypeId, long realnameId,
                             String status) {
        Ticket ticket = new Ticket();
        ticket.setId(id);
        ticket.setTicketNo("T" + id);
        ticket.setQrToken("qr-token-" + id);
        ticket.setQrVersion(1);
        ticket.setUserId(userId);
        ticket.setOrderId(orderId);
        ticket.setOrderItemId(orderItemId);
        ticket.setEventId(eventId);
        ticket.setSessionId(sessionId);
        ticket.setTicketTypeId(ticketTypeId);
        ticket.setTicketTypeName("【测试】票种");
        ticket.setSessionName("【测试】场次");
        ticket.setTicketCategory(TicketType.CATEGORY_NORMAL);
        ticket.setRealnameId(realnameId);
        ticket.setRealnameMask("测*");
        ticket.setUsedCount(0);
        ticket.setEntryLimit(1);
        ticket.setStatus(status);
        ticket.setExpireTime(LocalDateTime.now().minusHours(1));
        ticket.setTransferCount(0);
        ticket.setSource(Ticket.SOURCE_PURCHASE);
        mapper.insert(ticket);
        return id;
    }
}
