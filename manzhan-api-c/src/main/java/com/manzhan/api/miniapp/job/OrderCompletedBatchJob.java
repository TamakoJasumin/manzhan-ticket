package com.manzhan.api.miniapp.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.mapper.OrderMapper;
import com.manzhan.domain.order.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时任务 {@code order-completed-batch}：票券全部终态的 PAID 订单批量置完成
 * （BUSINESS-RULES §9 第 14 项，每小时；订单状态机 §2.1 {@code PAID → COMPLETED}）。
 *
 * <p><b>流转</b>：订单下票券全部为 {@code USED / EXPIRED / VOIDED / TRANSFERRED}
 * （无 {@code UNUSED / TRANSFERRING}）且订单仍 {@code PAID} → 置 {@code COMPLETED} + {@code finish_time}。
 *
 * <h3>没有它会怎样（本任务的存在理由）</h3>
 * <p>{@code COMPLETED} 是订单的<b>终态</b>，但状态机里没有任何同步入口会翻它：
 * 用户把票全部核销完后，订单会永远停在 {@code PAID}。后果不是「显示难看」而已 ——
 * 管理端订单 Tab 的「已完成」分组（{@code OrderTab}）收不到这些单，
 * 报表（{@code DashboardStatsService} / {@code ReportService} 的实付口径含 {@code COMPLETED}）
 * 与「我的订单」的用户观感都会与实际脱节。{@code event-finish} 只能覆盖
 * 「活动结束」这一个场景，日常的「全部核销完」靠本任务兜底。
 *
 * <h3>★ 为什么业务逻辑在 {@link OrderService#completeTerminalOrders}、本类只做调度壳</h3>
 * <p>「什么叫订单完成」是领域规则（终态集合、零票守卫、条件更新），
 * {@code event-finish} 的「{@code PAID} 订单批次置 {@code COMPLETED}」副作用复用同一判定 ——
 * 两个入口必须同口径，否则同一张订单会被两个任务判出两种结论。
 * 本类只负责「分布式锁 + 周期调度 + 扫描 + 执行统计」。
 *
 * <h3>为什么每轮只扫第 1 批、不翻页</h3>
 * <p>本任务会<b>改变被扫描数据的状态</b>（{@code PAID → COMPLETED}）。若用
 * {@code pageNo++} 翻页，第 1 页处理完后这批订单已不匹配查询条件，结果集整体前移 ——
 * 第 2 页会<b>跳过整批未处理的订单</b>（经典的分页漂移，详见
 * {@link TicketExpireJob} 类注释）。故每轮固定取第 1 页（≤ 500 条）后即收工，
 * 剩余的自然由下一轮（1 小时后）继续消化；按 {@code id} 升序保证确定性
 * （新支付的订单雪花 ID 更大，排在结果集尾部，不会挤掉未处理的老订单）。
 */
@Component
public class OrderCompletedBatchJob {

    private static final Logger log = LoggerFactory.getLogger(OrderCompletedBatchJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:order-completed-batch}。 */
    private static final String JOB_NAME = "order-completed-batch";

    /** 每轮最多处理条数（§9：每批 ≤ 1000）。 */
    private static final int BATCH_SIZE = 500;

    private final JobLockGuard jobLockGuard;
    private final OrderService orderService;
    private final OrderMapper orderMapper;

    public OrderCompletedBatchJob(JobLockGuard jobLockGuard,
                                  OrderService orderService,
                                  OrderMapper orderMapper) {
        this.jobLockGuard = jobLockGuard;
        this.orderService = orderService;
        this.orderMapper = orderMapper;
    }

    /**
     * 每小时一轮；启动后延迟 30 秒再跑第一轮，避开启动期依赖未就绪（Redis / 数据源）。
     *
     * <p>总开关 {@code manzhan.job.enabled} 由 {@code SchedulingConfig} 控制：
     * shared 默认 {@code false}，仅 prod / remote 分档置 {@code true}。
     */
    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT1H")
    public void run() {
        jobLockGuard.run(JOB_NAME, this::completeBatch);
    }

    private JobStats completeBatch() {
        // ★ 只查 id 列，状态条件下推到 SQL（分页插件改写成 LIMIT），
        //   不做「全表捞出再在 Java 里过滤」
        Page<Order> page = orderMapper.selectPage(
                new Page<>(1, BATCH_SIZE, false),
                new LambdaQueryWrapper<Order>()
                        .select(Order::getId)
                        .eq(Order::getStatus, Order.STATUS_PAID)
                        .orderByAsc(Order::getId));
        List<Order> batch = page.getRecords();
        if (batch.isEmpty()) {
            return JobStats.empty();
        }
        List<Long> candidateIds = batch.stream().map(Order::getId).toList();

        // 批量完成：内部逐条条件更新（WHERE id=? AND status='PAID'），
        // 中途异常时已完成的保持完成（幂等），剩余下一轮重扫；
        // 单轮整体异常由 JobLockGuard 记录为「失败 1 条」，不影响后续轮次。
        int completed = orderService.completeTerminalOrders(candidateIds);
        if (completed > 0) {
            log.info("order-completed-batch 本轮：候选 PAID={}, 置完成={}（其余含未核销/转让中票券，下轮继续）",
                    batch.size(), completed);
        }
        return JobStats.of(batch.size(), 0);
    }
}
