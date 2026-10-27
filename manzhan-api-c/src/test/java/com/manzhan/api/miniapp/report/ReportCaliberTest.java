package com.manzhan.api.miniapp.report;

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
import com.manzhan.domain.report.model.TicketTypeBoardVo;
import com.manzhan.domain.report.service.ReportService;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.entity.VerifyRecord;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.ticket.mapper.VerifyRecordMapper;
import com.manzhan.domain.user.entity.User;
import com.manzhan.domain.user.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 看板口径（{@code ReportCaliber}）的回归测试 —— B0 修复的三条不变量。
 *
 * <h3>为什么是集成测试而不是 Mockito</h3>
 * 这三条缺陷全部藏在 SQL 聚合里（{@code SUM(CASE WHEN ...)}、{@code COUNT(DISTINCT ...)}、
 * {@code IN (子查询)}）。用 mock 断言 wrapper 内容既脆弱又测不到真实执行结果，
 * 起真实上下文打真实库才能证明「修好了」。这与 {@code EventFinishJobTest} 的取舍一致。
 *
 * <h3>三条不变量</h3>
 * <ol>
 *   <li><b>转让不增加销量</b>：一次转让 = 原票 {@code TRANSFERRED} + 受让新票
 *       {@code source=TRANSFER}。旧实现两条都数，活动销量凭空 +1，还会出现「已售 &gt; 总库存」。</li>
 *   <li><b>核销率恒 ≤ 100%</b>：旧实现的分子是核销<b>次数</b>、分母是票券<b>张数</b>，
 *       VIP 票（entry_limit = N）一人入场 N 次就能把核销率顶到 N×100%。</li>
 *   <li><b>净销售额 = 支付 − 已退</b>：旧实现只 SUM(paid_amount)，退款后销售额只涨不跌。</li>
 * </ol>
 *
 * <p><b>零痕迹</b>：类级 {@code @Transactional} 全程回滚；合成数据落在 8.1e18 起的
 * 专属 ID 段（与演示数据 3.0e18 / seed-me 5e18 不重叠）。
 */
@SpringBootTest
@Transactional
class ReportCaliberTest {

    /** 测试数据 ID 段起点（与 JobTestFixtures 同段但不共用类，避免跨包可见性改造）。 */
    private static final long BASE = 8150000000000000000L;

    @Autowired
    private ReportService reportService;
    @Autowired
    private EventMapper eventMapper;
    @Autowired
    private EventSessionMapper eventSessionMapper;
    @Autowired
    private TicketTypeMapper ticketTypeMapper;
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderItemMapper orderItemMapper;
    @Autowired
    private TicketMapper ticketMapper;
    @Autowired
    private VerifyRecordMapper verifyRecordMapper;
    @Autowired
    private UserMapper userMapper;

    @Test
    @DisplayName("B0-1 转让受让的新票不计入销量（原票仍计入）")
    void 转让不增加售票张数() {
        long eventId = newEvent(BASE + 100);
        long sessionId = newSession(BASE + 101, eventId);
        long typeId = newTicketType(BASE + 102, eventId, sessionId, 1);
        Long userId = anyUserId();

        // 一单 2 张：A 已转出（TRANSFERRED），B 是受让得到的新票（source=TRANSFER）
        long orderId = newPaidOrder(BASE + 200, userId, eventId, sessionId, typeId, 2, 200L, 0L);
        newTicket(BASE + 300, userId, orderId, BASE + 201, eventId, sessionId, typeId,
                BASE + 400, Ticket.STATUS_TRANSFERRED, Ticket.SOURCE_PURCHASE);
        newTicket(BASE + 301, userId, orderId, BASE + 201, eventId, sessionId, typeId,
                BASE + 401, Ticket.STATUS_UNUSED, Ticket.SOURCE_TRANSFER);

        Map<String, Object> overview = reportService.overview(eventId, null, null, null);

        // 只应数原票一张；修复前这里是 2
        assertThat(asLong(overview.get("ticketCount"))).isEqualTo(1L);
        assertThat(asLong(overview.get("voidedTicketCount"))).isZero();
    }

    @Test
    @DisplayName("B0-2 VIP 多次入场：核销次数 4 次，核销率仍是 100%")
    void 多次入场不会让核销率突破百分之百() {
        long eventId = newEvent(BASE + 500);
        long sessionId = newSession(BASE + 501, eventId);
        // entry_limit = 4 的 VIP 票
        long typeId = newTicketType(BASE + 502, eventId, sessionId, 4);
        Long userId = anyUserId();

        long orderId = newPaidOrder(BASE + 600, userId, eventId, sessionId, typeId, 1, 100L, 0L);
        long ticketId = newTicket(BASE + 700, userId, orderId, BASE + 601, eventId, sessionId,
                typeId, BASE + 800, Ticket.STATUS_UNUSED, Ticket.SOURCE_PURCHASE);

        // 同一张票核销 4 次（entry_seq 1..4，uk_verify_ticket_seq 要求递增）
        for (int seq = 1; seq <= 4; seq++) {
            newVerify(BASE + 900 + seq, ticketId, userId, eventId, sessionId, seq,
                    VerifyRecord.METHOD_SCANNER, false);
        }

        Map<String, Object> overview = reportService.overview(eventId, null, null, null);

        assertThat(asLong(overview.get("ticketCount"))).isEqualTo(1L);
        // 核销次数（= 入场人次）是 4
        assertThat(asLong(overview.get("verifyCount"))).isEqualTo(4L);
        // 有效核销票券数是 1（去重）
        assertThat(asLong(overview.get("verifiedTicketCount"))).isEqualTo(1L);
        // 核销率 = 1 / 1 = 100%；修复前是 4 / 1 = 400%
        assertThat((BigDecimal) overview.get("verifyRate"))
                .isEqualByComparingTo(new BigDecimal("1.0000"));
    }

    @Test
    @DisplayName("B0-3 净销售额 = 支付 − 已退；核销/手工/撤销分列")
    void 净销售额扣除已完成退款() {
        long eventId = newEvent(BASE + 1000);
        long sessionId = newSession(BASE + 1001, eventId);
        long typeId = newTicketType(BASE + 1002, eventId, sessionId, 1);
        Long userId = anyUserId();

        // 一单 2 张，实付 200 元（20000 分），已退 50 元（5000 分）
        long orderId = newPaidOrder(BASE + 1100, userId, eventId, sessionId, typeId, 2, 10000L, 5000L);
        long t1 = newTicket(BASE + 1200, userId, orderId, BASE + 1101, eventId, sessionId, typeId,
                BASE + 1300, Ticket.STATUS_UNUSED, Ticket.SOURCE_PURCHASE);
        newTicket(BASE + 1201, userId, orderId, BASE + 1101, eventId, sessionId, typeId,
                BASE + 1301, Ticket.STATUS_VOIDED, Ticket.SOURCE_PURCHASE);
        // 被撤销的那条核销记录仍要计入「撤销数」，但不能计入「核销次数」
        newVerify(BASE + 1400, t1, userId, eventId, sessionId, 1, VerifyRecord.METHOD_MANUAL, true);
        newVerify(BASE + 1401, t1, userId, eventId, sessionId, 2, VerifyRecord.METHOD_MANUAL, false);

        Map<String, Object> overview = reportService.overview(eventId, null, null, null);

        assertThat(asLong(overview.get("salesAmount"))).isEqualTo(20000L);
        assertThat(asLong(overview.get("refundedAmount"))).isEqualTo(5000L);
        assertThat(asLong(overview.get("netSalesAmount"))).isEqualTo(15000L);
        // 2 张出票，1 张作废 → 有效 1 张
        assertThat(asLong(overview.get("ticketCount"))).isEqualTo(1L);
        assertThat(asLong(overview.get("voidedTicketCount"))).isEqualTo(1L);
        // 核销：1 条正常 + 1 条撤销
        assertThat(asLong(overview.get("verifyCount"))).isEqualTo(1L);
        assertThat(asLong(overview.get("revokedCount"))).isEqualTo(1L);
        assertThat(asLong(overview.get("manualVerifyCount"))).isEqualTo(1L);
        assertThat(overview.get("dataUpdatedAt")).isNotNull();
        assertThat(overview.get("serverTime")).isNotNull();
    }

    @Test
    @DisplayName("B0-4 票种表现表：一次取全表，未售出的票种也要出现")
    void 票种表现表覆盖未售出票种() {
        long eventId = newEvent(BASE + 2000);
        long sessionId = newSession(BASE + 2001, eventId);
        long soldType = newTicketType(BASE + 2002, eventId, sessionId, 1);
        long idleType = newTicketType(BASE + 2003, eventId, sessionId, 1);
        Long userId = anyUserId();

        long orderId = newPaidOrder(BASE + 2100, userId, eventId, sessionId, soldType, 1, 10000L, 0L);
        long ticketId = newTicket(BASE + 2200, userId, orderId, BASE + 2101, eventId, sessionId,
                soldType, BASE + 2300, Ticket.STATUS_UNUSED, Ticket.SOURCE_PURCHASE);
        newVerify(BASE + 2400, ticketId, userId, eventId, sessionId, 1,
                VerifyRecord.METHOD_SCANNER, false);

        TicketTypeBoardVo board = reportService.ticketTypeBoard(eventId, 100);

        assertThat(board.list()).hasSize(2);
        TicketTypeBoardVo.Row sold = board.list().stream()
                .filter(r -> soldType == r.ticketTypeId()).findFirst().orElseThrow();
        assertThat(sold.issuedCount()).isEqualTo(1);
        assertThat(sold.verifiedTicketCount()).isEqualTo(1);
        assertThat(sold.verifyRate()).isEqualByComparingTo(new BigDecimal("1.0000"));

        // 一张没卖的票种也要出现在表里（库存表要看得见它），且计数为 0、核销率为 null（不是 0%）
        TicketTypeBoardVo.Row idle = board.list().stream()
                .filter(r -> idleType == r.ticketTypeId()).findFirst().orElseThrow();
        assertThat(idle.issuedCount()).isZero();
        assertThat(idle.verifyRate()).isNull();
    }

    // ==================== 夹具 ====================

    private Long anyUserId() {
        List<User> users = userMapper.selectList(new LambdaQueryWrapper<User>().last("LIMIT 1"));
        if (users.isEmpty()) {
            throw new IllegalStateException("user 表为空：请先执行 scripts/reseed_demo.ps1");
        }
        return users.get(0).getId();
    }

    private long newEvent(long id) {
        LocalDateTime now = LocalDateTime.now();
        Event event = new Event();
        event.setId(id);
        event.setTitle("【B0测试】口径-" + id);
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(Event.TYPE_TICKET);
        event.setStartTime(now.minusDays(1));
        event.setEndTime(now.plusDays(1));
        event.setStatus(Event.STATUS_ON_SALE);
        eventMapper.insert(event);
        return id;
    }

    private long newSession(long id, long eventId) {
        EventSession session = new EventSession();
        session.setId(id);
        session.setEventId(eventId);
        session.setSessionName("【B0测试】场次");
        session.setSessionDate(LocalDate.now());
        session.setStartTime(LocalDateTime.now().minusHours(3));
        session.setEndTime(LocalDateTime.now().plusHours(3));
        session.setCheckinRule(EventSession.RULE_DATE_MATCH);
        session.setEntryLimitDefault(1);
        session.setStatus(EventSession.STATUS_ENABLED);
        eventSessionMapper.insert(session);
        return id;
    }

    private long newTicketType(long id, long eventId, Long sessionId, int entryLimit) {
        TicketType type = new TicketType();
        type.setId(id);
        type.setEventId(eventId);
        type.setSessionId(sessionId);
        type.setSessionBindType(sessionId == null ? "EVENT_WIDE" : "SINGLE_SESSION");
        type.setName("【B0测试】票种-" + id);
        type.setTicketCategory(TicketType.CATEGORY_NORMAL);
        type.setPrice(10000L);
        type.setTotalStock(100);
        type.setSoldStock(0);
        type.setLockedStock(0);
        type.setAvailableStock(100);
        type.setEntryLimit(entryLimit);
        type.setLimitPerOrder(6);
        type.setLimitPerIdcard(1);
        type.setLimitScope("PER_TICKET_TYPE");
        type.setRefundRollbackStock(false);
        type.setStatus("ON_SALE");
        ticketTypeMapper.insert(type);
        return id;
    }

    private long newPaidOrder(long id, Long userId, long eventId, Long sessionId,
                              long typeId, int quantity, long unitPrice, long refundedAmount) {
        String orderNo = "B0" + id;
        long total = unitPrice * quantity;
        Order order = new Order();
        order.setId(id);
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setEventId(eventId);
        order.setTotalAmount(total);
        order.setDiscountAmount(0L);
        order.setPayAmount(total);
        order.setPaidAmount(total);
        order.setRefundedAmount(refundedAmount);
        order.setItemCount(quantity);
        order.setTicketCount(quantity);
        order.setStatus(Order.STATUS_PAID);
        order.setPayType("WXPAY");
        order.setPayTime(LocalDateTime.now().minusHours(2));
        order.setExpireTime(LocalDateTime.now().minusHours(3));
        order.setSource("MINIAPP");
        orderMapper.insert(order);

        OrderItem item = new OrderItem();
        item.setId(id + 1);
        item.setOrderId(id);
        item.setOrderNo(orderNo);
        item.setUserId(userId);
        item.setEventId(eventId);
        item.setSessionId(sessionId);
        item.setTicketTypeId(typeId);
        item.setTicketTypeName("【B0测试】票种");
        item.setSessionName("【B0测试】场次");
        item.setTicketCategory(TicketType.CATEGORY_NORMAL);
        item.setUnitPrice(unitPrice);
        item.setQuantity(quantity);
        item.setTotalAmount(total);
        item.setTicketCount(quantity);
        item.setRefundQuantity(0);
        item.setEntryLimitSnapshot(1);
        orderItemMapper.insert(item);
        return id;
    }

    private long newTicket(long id, Long userId, long orderId, long orderItemId,
                           long eventId, Long sessionId, long typeId, long realnameId,
                           String status, String source) {
        Ticket ticket = new Ticket();
        ticket.setId(id);
        ticket.setTicketNo("B0T" + id);
        ticket.setQrToken("b0-qr-" + id);
        ticket.setQrVersion(1);
        ticket.setUserId(userId);
        ticket.setOrderId(orderId);
        ticket.setOrderItemId(orderItemId);
        ticket.setEventId(eventId);
        ticket.setSessionId(sessionId);
        ticket.setTicketTypeId(typeId);
        ticket.setTicketTypeName("【B0测试】票种");
        ticket.setSessionName("【B0测试】场次");
        ticket.setTicketCategory(TicketType.CATEGORY_NORMAL);
        ticket.setRealnameId(realnameId);
        ticket.setRealnameMask("测*");
        ticket.setUsedCount(0);
        ticket.setEntryLimit(1);
        ticket.setStatus(status);
        ticket.setExpireTime(LocalDateTime.now().plusHours(3));
        ticket.setTransferCount(0);
        ticket.setSource(source);
        ticketMapper.insert(ticket);
        return id;
    }

    private void newVerify(long id, long ticketId, Long userId, long eventId, Long sessionId,
                           int entrySeq, String method, boolean revoked) {
        VerifyRecord record = new VerifyRecord();
        record.setId(id);
        record.setTicketId(ticketId);
        record.setTicketNo("B0TV" + ticketId);
        record.setUserId(userId);
        record.setEventId(eventId);
        record.setSessionId(sessionId);
        record.setEntrySeq(entrySeq);
        record.setVerifyMethod(method);
        record.setVerifyChannel(VerifyRecord.CHANNEL_MOBILE);
        record.setVerifyAdminId(1L);
        record.setVerifyAdminName("B0测试核销员");
        record.setVerifyTime(LocalDateTime.now().minusMinutes(30));
        record.setIsRevoked(revoked);
        verifyRecordMapper.insert(record);
    }

    /** 后端计数字段类型不统一（基本类型 long / 包装 Integer），统一按 Number 读。 */
    private static Long asLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}
