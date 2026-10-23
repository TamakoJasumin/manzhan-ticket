package com.manzhan.domain.event.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.domain.event.entity.Event;
import com.manzhan.domain.event.mapper.EventMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.service.OrderService;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务 {@code event-finish} 的领域逻辑（BUSINESS-RULES §9 第 4 项，每小时，归属 {@code manzhan-api-c}）。
 *
 * <p><b>流转</b>（§3.5.2 流转矩阵「活动结束」行）：{@code event: ON_SALE / OFF_SHELF → FINISHED}（终态），
 * 三个副作用：未核销票券 {@code UNUSED → EXPIRED}；{@code PAID} 订单批次置 {@code COMPLETED}；
 * 清 C 端活动浏览缓存（{@code FINISHED} 对 C 端不可见）。
 *
 * <h3>没有它会怎样（本任务的存在理由）</h3>
 * <p>活动结束时间过了，{@code event.status} 却永远停在 {@code ON_SALE}：C 端列表继续展示
 * 「已结束」的漫展、用户点进去还能看到票种与「购买」入口（能否下单另由票种开售时间把关，
 * 但列表与详情页的展示已经是错的）；更重要的是<b>未核销票券永远不会置 {@code EXPIRED}</b> ——
 * 虽然 {@code ticket-expire} 按场次时间也能兜掉大部分，但「活动已结束」这个事实本身
 * 需要一个权威的状态落点，报表（GMV / 完单率）也依赖 {@code FINISHED} 与订单 {@code COMPLETED} 收敛。
 *
 * <h3>★ 为什么判定条件是 {@code end_time < now} 而不读 {@code event_finish_delay_hours}</h3>
 * <p>§3.5.2 写的是 {@code now > event.end_time + event_finish_delay_hours}（<b>默认 0 小时，即到点即结束</b>），
 * 而 §9 第 4 项的权威任务定义就是 {@code now > event.end_time}。全仓没有任何地方配置过该延迟
 * （grep 零命中），默认值 0 下两个公式等价。此处按 §9 实现，<b>不引入一个无人配置的配置项</b>；
 * 若未来真要延迟结束，加一个 {@code @Value} 默认 0 即可，调用方无感。
 *
 * <h3>幂等与并发：条件更新</h3>
 * <p>活动状态更新带 {@code WHERE status IN (ON_SALE, OFF_SHELF)}：重复执行第二次匹配 0 行、
 * 直接返回 {@code false}；与管理端「手动下架 / 重新上架」的并发也只有一方能改成功，
 * 不会出现「刚上架的活动被定时任务改回 FINISHED」。票券与订单的更新同理带状态条件。
 *
 * <h3>为什么每轮只扫第 1 批、不翻页</h3>
 * <p>与 {@code TicketExpireJob} / {@code OrderTimeoutCloseJob} 同款分页漂移问题：
 * 本任务会改变被扫描数据的状态（{@code ON_SALE → FINISHED}），{@code pageNo++} 翻页会让
 * 已处理的行跌出结果集、整批前移，从而<b>漏掉未处理的活动</b>。每轮固定取第 1 批
 * （≤ {@link #DEFAULT_BATCH_SIZE} 条），剩余由下一轮（1 小时后）继续；
 * 从日志的「活动到期 / 结束成功」计数可观察积压是否收敛。
 *
 * <h3>「写操作日志」副作用的口径说明</h3>
 * <p>§3.5.2 的副作用列写了「写操作日志」，但 {@code admin_operation_log} 位于
 * {@code com.manzhan.domain.admin..*}，被 C 端（{@code MiniAppApplication}）的
 * {@code @ComponentScan} 显式排除、Mapper 也不在白名单 —— <b>C 端进程物理上写不了这张表</b>，
 * 这与既有四个 C 端任务（order-timeout-close / ticket-expire / transfer-expire / stock-reconcile）
 * 的口径一致：它们的「操作日志」就是 {@code JobLockGuard} 的统一执行日志
 * （任务名、处理条数、失败条数、耗时）加本类的 {@code log.info} 明细行。
 * 若未来要落 {@code admin_operation_log}，应由管理端侧补一个只读投影任务，而不是给 C 端开 admin 包的口子。
 */
@Service
public class EventFinishService {

    private static final Logger log = LoggerFactory.getLogger(EventFinishService.class);

    /** 每轮扫描的活动数（§9「批量分页处理，每批 ≤ 1000」；活动量级小，500 足够）。 */
    public static final int DEFAULT_BATCH_SIZE = 500;

    /** 单活动内每批订单数（与 {@link OrderService} 的 CHUNK_SIZE 同量级）。 */
    private static final int ORDER_BATCH_SIZE = 500;

    private final EventMapper eventMapper;
    private final OrderMapper orderMapper;
    private final TicketMapper ticketMapper;
    private final OrderService orderService;
    private final EventBrowseService eventBrowseService;

    public EventFinishService(EventMapper eventMapper,
                              OrderMapper orderMapper,
                              TicketMapper ticketMapper,
                              OrderService orderService,
                              EventBrowseService eventBrowseService) {
        this.eventMapper = eventMapper;
        this.orderMapper = orderMapper;
        this.ticketMapper = ticketMapper;
        this.orderService = orderService;
        this.eventBrowseService = eventBrowseService;
    }

    /**
     * 扫描本轮到期的活动 ID（只读，供调度壳遍历）。
     *
     * <p>条件：{@code status IN (ON_SALE, OFF_SHELF) AND end_time < now}，
     * 按 {@code id} 升序取第 1 批。{@code DRAFT} / {@code PENDING_REVIEW} 不在范围内 ——
     * 它们尚未产生销售，结束时间过了也应等待管理端处置（编辑 / 上架 / 删除），
     * 定时任务替它们翻 {@code FINISHED} 会剥夺管理端的编辑权（{@code FINISHED} 是终态、不可编辑）。
     *
     * @param batchSize 每轮条数（≤ 1000）
     * @return 到期活动 ID 列表（已按 id 升序）
     */
    public List<Long> scanExpiredEventIds(int batchSize) {
        Page<Event> page = eventMapper.selectPage(
                new Page<>(1, batchSize, false),
                new LambdaQueryWrapper<Event>()
                        .select(Event::getId)
                        .in(Event::getStatus, Event.STATUS_ON_SALE, Event.STATUS_OFF_SHELF)
                        .lt(Event::getEndTime, LocalDateTime.now())
                        .orderByAsc(Event::getId));
        return page.getRecords().stream().map(Event::getId).toList();
    }

    /**
     * 结束单个活动：状态翻转 + 三个副作用，<b>单活动一个事务</b>（§9「单条处理独立事务」）。
     *
     * <p>必须经 Spring 代理调用（从其它 Bean 注入后调用）@{@link Transactional} 才生效；
     * 类内自调用会退化为无事务，那是本方法刻意不用的写法。
     *
     * <h3>副作用 1：未核销票券置 EXPIRED —— 只动 {@code UNUSED}</h3>
     * <p>{@code USED} 已核销、{@code EXPIRED}/{@code VOIDED}/{@code TRANSFERRED} 是终态，都不碰；
     * {@code TRANSFERRING} 是<b>转让进行中的冻结态</b>，刻意不碰：它应由 {@code transfer-expire}
     * 按 24 小时有效期失效、回退 {@code UNUSED} 后，再由 {@code ticket-expire} 按场次时间置
     * {@code EXPIRED}。本任务按 {@code event_id} 一把批量改，若误伤冻结票，
     * 会让「转让单仍 PENDING、票券却已 EXPIRED」—— {@code claim()} 领不回来也失效不掉，票卡死。
     *
     * <h3>副作用 2：PAID 订单批次置 COMPLETED —— 与 {@code order-completed-batch} 同一判定</h3>
     * <p>§3.5.2 原文是「{@code PAID} 订单批次置 {@code COMPLETED}」，但含
     * {@code TRANSFERRING} 在转让让单的订单<b>不提前判完成</b>：转让结果未定
     * （被领取 → {@code TRANSFERRED} / 超时退回 → {@code UNUSED} → 下一轮置 {@code EXPIRED}），
     * 两种结局最终都满足「全部终态」。提前完成会与 §9 第 14 项
     * {@code order-completed-batch} 的判定口径（无 {@code UNUSED}/{@code TRANSFERRING}）冲突，
     * 同一张订单被两个任务判出两种结论。故复用 {@link OrderService#completeTerminalOrders}，
     * 本轮完成能完成的，剩余转让单留给后续轮次收敛（每轮无进展即退出循环，不会死循环）。
     *
     * @param eventId 活动 ID
     * @return {@code true} = 本轮确实执行了结束（状态已翻转）；{@code false} = 状态已变（并发 / 重复执行），无任何写入
     */
    @Transactional
    public boolean finishEvent(Long eventId) {
        // 1) 条件更新活动状态：只有当前仍 ON_SALE / OFF_SHELF 才会被改写。
        //    updated_by 置 null = 系统触发（与管理端 operatorId 写入区分）。
        int rows = eventMapper.update(null, new LambdaUpdateWrapper<Event>()
                .eq(Event::getId, eventId)
                .in(Event::getStatus, Event.STATUS_ON_SALE, Event.STATUS_OFF_SHELF)
                .set(Event::getStatus, Event.STATUS_FINISHED)
                .set(Event::getUpdatedBy, null));
        if (rows == 0) {
            // 已被并发结束 / 管理端又改了状态：不是失败，直接跳过
            log.debug("活动状态已变更（非 ON_SALE / OFF_SHELF），跳过结束处理：eventId={}", eventId);
            return false;
        }

        // 2) 未核销票券置 EXPIRED（一条集合 UPDATE，按 event_id 批量）
        int expiredTickets = ticketMapper.update(null, new LambdaUpdateWrapper<Ticket>()
                .eq(Ticket::getEventId, eventId)
                .eq(Ticket::getStatus, Ticket.STATUS_UNUSED)
                .set(Ticket::getStatus, Ticket.STATUS_EXPIRED)
                .set(Ticket::getUpdatedBy, null));

        // 3) PAID 订单批次置 COMPLETED（固定第 1 批循环，无进展即退出）
        int completedOrders = 0;
        while (true) {
            List<Long> paidIds = listPaidOrderIds(eventId, ORDER_BATCH_SIZE);
            if (paidIds.isEmpty()) {
                break;
            }
            int done = orderService.completeTerminalOrders(paidIds);
            completedOrders += done;
            if (done == 0 || paidIds.size() < ORDER_BATCH_SIZE) {
                // done == 0：剩余订单都含 UNUSED / TRANSFERRING（典型：转让未领取），
                //           本轮再无进展，退出等下一轮（避免同一批反复扫的死循环）；
                // size < 批量：本活动 PAID 订单已全部扫完。
                break;
            }
        }

        // 4) 清 C 端浏览缓存：FINISHED 对 C 端不可见（§3.5.1），不清则列表 / 详情
        //    还会继续展示已结束活动（缓存 TTL 5 分钟的脏读窗口）。
        //    失败只记日志不抛：业务数据已写成功，缓存有 TTL 兜底（与 EventService 同口径）。
        evictBrowseCache(eventId);

        log.info("活动已结束：eventId={}, 未核销票券置过期={}, PAID 订单置完成={}",
                eventId, expiredTickets, completedOrders);
        return true;
    }

    /** 取某活动仍为 PAID 的订单 ID（只查 id 列，固定第 1 批，按 id 升序保证确定性）。 */
    private List<Long> listPaidOrderIds(Long eventId, int limit) {
        Page<Order> page = orderMapper.selectPage(
                new Page<>(1, limit, false),
                new LambdaQueryWrapper<Order>()
                        .select(Order::getId)
                        .eq(Order::getStatus, Order.STATUS_PAID)
                        .eq(Order::getEventId, eventId)
                        .orderByAsc(Order::getId));
        return page.getRecords().stream().map(Order::getId).toList();
    }

    private void evictBrowseCache(Long eventId) {
        try {
            eventBrowseService.evictCaches(eventId);
        } catch (Exception ex) {
            log.warn("清活动浏览缓存失败（业务写入已成功，等 TTL 过期即可）：eventId={}", eventId, ex);
        }
    }
}
