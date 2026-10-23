package com.manzhan.api.miniapp.job;

import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.mapper.EventSessionMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderItemMapper;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.service.OrderService;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.mapper.RealnameMapper;
import com.manzhan.domain.user.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code order-completed-batch} 判定逻辑的集成测试（BUSINESS-RULES §9 第 14 项）。
 *
 * <p>与 {@link EventFinishJobTest} 的分工：那个测「活动结束」链路（含订单完成副作用），
 * 本类专测「订单完成」判定本身 —— {@link OrderService#completeTerminalOrders} 的
 * 终态口径、{@code TRANSFERRING} 阻断、零票守卫、幂等。这是 {@code event-finish} 与
 * {@code order-completed-batch} <b>共用</b>的判定，两侧必须同口径，故单独锁行为。
 *
 * <p>零数据痕迹：类级 {@code @Transactional} 回滚 + {@link JobTestFixtures#BASE} 专属 ID 段。
 */
@SpringBootTest
@Transactional
class OrderCompletedBatchJobTest {

    @Autowired
    private OrderService orderService;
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
    private RealnameMapper realnameMapper;
    @Autowired
    private UserMapper userMapper;

    @Test
    @DisplayName("批次完成：全部终态才完成；TRANSFERRING 阻断；零票订单跳过；重复执行幂等")
    void 批次完成判定() {
        LocalDateTime now = LocalDateTime.now();
        Long userId = JobTestFixtures.anyUserId(userMapper);

        // 一个未到期的 ON_SALE 活动（隔离 event-finish 干扰：本类只测订单完成判定）
        long eventId = JobTestFixtures.BASE + 100;
        com.manzhan.domain.event.entity.Event event = new com.manzhan.domain.event.entity.Event();
        event.setId(eventId);
        event.setTitle("【测试】未到期活动");
        event.setCoverUrl("/api/public/file/test-cover.png");
        event.setEventType(com.manzhan.domain.event.entity.Event.TYPE_TICKET);
        event.setStartTime(now.plusHours(1));
        event.setEndTime(now.plusDays(1));
        event.setStatus(com.manzhan.domain.event.entity.Event.STATUS_ON_SALE);
        eventMapper.insert(event);
        long sessionId = JobTestFixtures.createSession(eventSessionMapper, JobTestFixtures.BASE + 101, eventId);
        long ticketTypeId = JobTestFixtures.createTicketType(ticketTypeMapper, JobTestFixtures.BASE + 102, eventId, sessionId);

        // 订单 A：UNUSED + TRANSFERRING → 有进行中票，阻断
        long orderA = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 103, userId, eventId, sessionId, ticketTypeId, 2);
        long realnameA1 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 110, userId);
        long realnameA2 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 111, userId);
        long ticketA1 = JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 120, userId,
                orderA, orderA + 1_000_000L, eventId, sessionId, ticketTypeId, realnameA1, Ticket.STATUS_UNUSED);
        long ticketA2 = JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 121, userId,
                orderA, orderA + 1_000_000L, eventId, sessionId, ticketTypeId, realnameA2, Ticket.STATUS_TRANSFERRING);

        // 订单 B：USED + EXPIRED → 全部终态，可完成
        long orderB = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 104, userId, eventId, sessionId, ticketTypeId, 2);
        long realnameB1 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 112, userId);
        long realnameB2 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 113, userId);
        JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 122, userId,
                orderB, orderB + 1_000_000L, eventId, sessionId, ticketTypeId, realnameB1, Ticket.STATUS_USED);
        JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 123, userId,
                orderB, orderB + 1_000_000L, eventId, sessionId, ticketTypeId, realnameB2, Ticket.STATUS_EXPIRED);

        // 订单 C：PAID 零票券 → 数据异常，跳过（不完成也不抛错）
        long orderC = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 105, userId, eventId, sessionId, ticketTypeId, 0);

        // ============ 1. 混合批次：只有 B 完成 ============
        int completed = orderService.completeTerminalOrders(List.of(orderA, orderB, orderC));
        assertThat(completed).isEqualTo(1);
        assertThat(orderMapper.selectById(orderA).getStatus()).isEqualTo(Order.STATUS_PAID);
        assertThat(orderMapper.selectById(orderB).getStatus()).isEqualTo(Order.STATUS_COMPLETED);
        assertThat(orderMapper.selectById(orderB).getFinishTime()).isNotNull();
        assertThat(orderMapper.selectById(orderC).getStatus()).isEqualTo(Order.STATUS_PAID);

        // ============ 2. 幂等：B 已非 PAID，再跑一次 0 完成 ============
        assertThat(orderService.completeTerminalOrders(List.of(orderB))).isZero();
        assertThat(orderMapper.selectById(orderB).getStatus()).isEqualTo(Order.STATUS_COMPLETED);

        // ============ 3. 转让结局收敛：A1 核销、A2 被领取，两张都终态后 A 随即可完成 ============
        ticketMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Ticket>()
                .eq(Ticket::getId, ticketA1)
                .set(Ticket::getStatus, Ticket.STATUS_USED));
        ticketMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Ticket>()
                .eq(Ticket::getId, ticketA2)
                .set(Ticket::getStatus, Ticket.STATUS_TRANSFERRED));
        assertThat(orderService.completeTerminalOrders(List.of(orderA))).isEqualTo(1);
        assertThat(orderMapper.selectById(orderA).getStatus()).isEqualTo(Order.STATUS_COMPLETED);
        assertThat(orderMapper.selectById(orderA).getFinishTime()).isNotNull();

        // ============ 4. 空 / null 入参安全 ============
        assertThat(orderService.completeTerminalOrders(List.of())).isZero();
        assertThat(orderService.completeTerminalOrders(null)).isZero();
    }
}
