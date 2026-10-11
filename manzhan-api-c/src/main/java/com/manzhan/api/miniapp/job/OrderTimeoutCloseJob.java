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

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务 {@code order-timeout-close}：超时未支付订单自动关单（BUSINESS-RULES §9 第 1 项，每 1 分钟）。
 *
 * <p><b>流转</b>：{@code PENDING_PAY → CLOSED}，并释放锁定库存（BR-PAY-007 / BR-STK-004）。
 * 没有它，超时订单会<b>永远挂在那里占用库存</b>，票明明卖不掉却显示「已锁定」。
 *
 * <h3>★ 为什么复用 {@link OrderService#closeOrder} 而不另写关单逻辑</h3>
 * <p>关单看着只是「改个状态」，实际要做三件事：释放 {@code locked_stock}、回补
 * {@code available_stock}、写 {@code UNLOCK} 库存流水。<b>另写一套必然漏掉流水</b>，
 * 届时库存对账（{@code stock-reconcile}）会发现「DB 三列不自洽」却查无出处。
 * 复用也顺带拿到它的幂等保护（已 {@code CLOSED} 直接返回、非 {@code PENDING_PAY} 拒绝）。
 *
 * <h3>为什么每轮只处理一批、不 while 翻页</h3>
 * <p>本任务会<b>改变被扫描数据的状态</b>（{@code PENDING_PAY → CLOSED}）。若用
 * {@code pageNo++} 翻页，第 1 页处理完后这批订单已不匹配查询条件，
 * 结果集整体前移 —— 第 2 页会<b>跳过 500 条未处理的订单</b>（经典的分页漂移）。
 * 故每轮固定取第 1 页（≤ 500 条）后即收工，剩余的自然由下一轮（1 分钟后）继续消化。
 * 这与 §9「批量分页处理（每批 ≤ 1000）」一致，且可从日志的「处理条数」观察积压是否收敛。
 *
 * <h3>{@code expire_time} 为 NULL 的订单</h3>
 * <p>{@code lt} 条件不匹配 NULL，这些订单会被跳过 —— <b>这是刻意的</b>：
 * 宁可漏关也不能误关。{@code OrderCreateService} 建单时必定写入 {@code expire_time}，
 * 出现 NULL 属于数据异常，应在数据侧修复而不是让定时任务兜底。
 *
 * <p><b>支付边界</b>：判定只依赖订单自身的 {@code expire_time}，
 * 不调用任何微信支付查询接口（{@code order-pay-query} 属支付能力，不在本次范围）。
 */
@Component
public class OrderTimeoutCloseJob {

    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutCloseJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:order-timeout-close}。 */
    private static final String JOB_NAME = "order-timeout-close";

    /** 每轮最多处理条数（§9：每批 ≤ 1000）。 */
    private static final int BATCH_SIZE = 500;

    /** 锁租约：大于 1 分钟的执行周期，避免上一轮未跑完锁就过期、下一轮并发进来。 */
    private static final long LEASE_SECONDS = 90L;

    /** 关单原因（{@code OrderService#closeOrder} 要求非空）。{@code null} 的 operatorId 表示系统触发。 */
    private static final String CLOSE_REASON = "超时未支付自动关闭";

    private final JobLockGuard jobLockGuard;
    private final OrderService orderService;
    private final OrderMapper orderMapper;

    public OrderTimeoutCloseJob(JobLockGuard jobLockGuard,
                                OrderService orderService,
                                OrderMapper orderMapper) {
        this.jobLockGuard = jobLockGuard;
        this.orderService = orderService;
        this.orderMapper = orderMapper;
    }

    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT1M")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::closeTimeoutBatch);
    }

    private JobStats closeTimeoutBatch() {
        // ★ 只查 id 列，状态与超时条件全部下推到 SQL（分页插件改写成 LIMIT），
        //   不做「全表捞出再在 Java 里过滤」
        Page<Order> page = orderMapper.selectPage(
                new Page<>(1, BATCH_SIZE, false),
                new LambdaQueryWrapper<Order>()
                        .select(Order::getId)
                        .eq(Order::getStatus, Order.STATUS_PENDING_PAY)
                        .lt(Order::getExpireTime, LocalDateTime.now()));
        List<Order> batch = page.getRecords();
        if (batch.isEmpty()) {
            return JobStats.empty();
        }

        int processed = 0;
        int failed = 0;
        for (Order order : batch) {
            processed++;
            try {
                // 单条独立事务（closeOrder 自带 @Transactional），单条失败不影响其余
                orderService.closeOrder(null, order.getId(), CLOSE_REASON);
            } catch (Exception ex) {
                failed++;
                // 已 CLOSED / 状态已变更属于正常竞态（例如用户刚好付了款），降级为 warn 不算失败
                log.error("超时关单失败，下轮重扫：orderId={}", order.getId(), ex);
            }
        }
        return JobStats.of(processed, failed);
    }
}
