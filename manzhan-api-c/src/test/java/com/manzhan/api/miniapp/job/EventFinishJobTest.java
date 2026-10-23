package com.manzhan.api.miniapp.job;

import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.event.service.EventFinishService;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import com.manzhan.domain.user.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code event-finish} 定时任务的领域逻辑集成测试（BUSINESS-RULES §9 第 4 项）。
 *
 * <p><b>为什么用 {@code @SpringBootTest} 而不是 Mockito 单测</b>：本任务的核心风险
 * 全在「SQL 层」—— 条件更新是否带状态保护、集合更新是否误伤 {@code TRANSFERRING}、
 * 分页扫描是否漏活动。这些用 mock mapper 断言 wrapper 内容既脆弱又测不到真实执行计划，
 * 不如起真实上下文打真实 MariaDB。
 *
 * <p><b>零数据痕迹</b>：类级 {@code @Transactional} 让整场测试在事务里跑完即回滚；
 * 合成数据全部落在 {@link JobTestFixtures#BASE} 起的专属 ID 段，与演示数据不重叠。
 * 唯一的例外是扫描方法会顺带读到演示库里的历史数据（只读），不影响断言。
 *
 * <p><b>场景设计</b>（一个活动覆盖全部边界）：
 * <ul>
 *   <li>订单 A：2 张票 = {@code UNUSED} + {@code TRANSFERRING} → 活动结束后订单<b>不</b>完成
 *       （转让中冻结票刻意不碰，订单留给 {@code order-completed-batch} 后续收敛）；</li>
 *   <li>订单 B：1 张 {@code USED}（全部终态）→ 活动结束后<b>立即</b>完成；</li>
 *   <li>订单 C：{@code PAID} 但零票券（数据异常）→ <b>不</b>完成、不报错；</li>
 *   <li>草稿活动：已过结束时间但 {@code DRAFT} → 不在扫描范围、{@code finishEvent} 直接拒绝。</li>
 * </ul>
 */
@SpringBootTest
@Transactional
class EventFinishJobTest {

    @Autowired
    private ApplicationContext applicationContext;
    @Autowired
    private EventFinishService eventFinishService;
    @Autowired
    private EventMapper eventMapper;
    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private TicketMapper ticketMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private com.manzhan.domain.event.mapper.EventSessionMapper eventSessionMapper;
    @Autowired
    private com.manzhan.domain.event.mapper.TicketTypeMapper ticketTypeMapper;
    @Autowired
    private com.manzhan.domain.order.mapper.OrderItemMapper orderItemMapper;
    @Autowired
    private com.manzhan.domain.user.mapper.RealnameMapper realnameMapper;

    @Test
    @DisplayName("两个 Job 完成组件注册（@Component 扫描生效）")
    void 两个Job完成组件注册() {
        assertThat(applicationContext.getBeanNamesForType(EventFinishJob.class)).isNotEmpty();
        assertThat(applicationContext.getBeanNamesForType(OrderCompletedBatchJob.class)).isNotEmpty();
    }

    @Test
    @DisplayName("event-finish：到期活动三副作用；转让中订单不提前完成；零票订单不动；草稿不扫")
    void eventFinish三副作用与边界() {
        LocalDateTime now = LocalDateTime.now();
        Long userId = JobTestFixtures.anyUserId(userMapper);

        // ============ 夹具：一个到期 ON_SALE 活动 + 三种订单形态 ============
        long eventId = JobTestFixtures.createExpiredOnSaleEvent(eventMapper, JobTestFixtures.BASE + 1, now);
        long sessionId = JobTestFixtures.createSession(eventSessionMapper, JobTestFixtures.BASE + 2, eventId);
        long ticketTypeId = JobTestFixtures.createTicketType(ticketTypeMapper, JobTestFixtures.BASE + 3, eventId, sessionId);

        // 订单 A：UNUSED + TRANSFERRING 各一张（转让进行中，订单不应被判完成）
        long orderA = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 4, userId, eventId, sessionId, ticketTypeId, 2);
        long realnameA1 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 10, userId);
        long realnameA2 = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 11, userId);
        long ticketA1 = JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 20, userId,
                orderA, orderA + 1_000_000L, eventId, sessionId, ticketTypeId, realnameA1, Ticket.STATUS_UNUSED);
        long ticketA2 = JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 21, userId,
                orderA, orderA + 1_000_000L, eventId, sessionId, ticketTypeId, realnameA2, Ticket.STATUS_TRANSFERRING);

        // 订单 B：一张 USED（全部终态，活动结束即应完成）
        long orderB = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 5, userId, eventId, sessionId, ticketTypeId, 1);
        long realnameB = JobTestFixtures.createRealname(realnameMapper, JobTestFixtures.BASE + 12, userId);
        JobTestFixtures.createTicket(ticketMapper, JobTestFixtures.BASE + 22, userId,
                orderB, orderB + 1_000_000L, eventId, sessionId, ticketTypeId, realnameB, Ticket.STATUS_USED);

        // 订单 C：PAID 但零票券（数据异常守卫）
        long orderC = JobTestFixtures.createPaidOrder(orderMapper, orderItemMapper,
                JobTestFixtures.BASE + 6, userId, eventId, sessionId, ticketTypeId, 0);

        // 草稿活动：已到期但 DRAFT，不应被扫描 / 结束
        long draftEventId = JobTestFixtures.createExpiredDraftEvent(eventMapper, JobTestFixtures.BASE + 7, now);

        // ============ 1. 扫描：ON_SALE 到期在列，DRAFT 不在列 ============
        List<Long> scanned = eventFinishService.scanExpiredEventIds(500);
        assertThat(scanned).contains(eventId);
        assertThat(scanned).doesNotContain(draftEventId);

        // ============ 2. 结束活动：三副作用 ============
        assertThat(eventFinishService.finishEvent(eventId)).isTrue();

        // 2a. 活动 → FINISHED
        assertThat(eventMapper.selectById(eventId).getStatus()).isEqualTo(Event.STATUS_FINISHED);

        // 2b. 未核销票券 → EXPIRED；TRANSFERRING 冻结票刻意不碰
        assertThat(ticketMapper.selectById(ticketA1).getStatus()).isEqualTo(Ticket.STATUS_EXPIRED);
        assertThat(ticketMapper.selectById(ticketA2).getStatus()).isEqualTo(Ticket.STATUS_TRANSFERRING);

        // 2c. 订单：B（全部终态）完成且写 finish_time；A（转让中）与 C（零票）保持 PAID
        Order reloadedA = orderMapper.selectById(orderA);
        Order reloadedB = orderMapper.selectById(orderB);
        Order reloadedC = orderMapper.selectById(orderC);
        assertThat(reloadedA.getStatus()).isEqualTo(Order.STATUS_PAID);
        assertThat(reloadedB.getStatus()).isEqualTo(Order.STATUS_COMPLETED);
        assertThat(reloadedB.getFinishTime()).isNotNull();
        assertThat(reloadedC.getStatus()).isEqualTo(Order.STATUS_PAID);

        // ============ 3. 幂等：重复结束返回 false 且无任何写入 ============
        assertThat(eventFinishService.finishEvent(eventId)).isFalse();
        assertThat(eventMapper.selectById(eventId).getStatus()).isEqualTo(Event.STATUS_FINISHED);

        // ============ 4. DRAFT 活动拒绝结束（状态机边界） ============
        assertThat(eventFinishService.finishEvent(draftEventId)).isFalse();
        assertThat(eventMapper.selectById(draftEventId).getStatus()).isEqualTo(Event.STATUS_DRAFT);
    }
}
