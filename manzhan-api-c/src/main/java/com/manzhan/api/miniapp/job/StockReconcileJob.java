package com.manzhan.api.miniapp.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.event.model.StockReconcileResult;
import com.manzhan.domain.event.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时任务 {@code stock-reconcile}：库存对账（BUSINESS-RULES §9 第 7 项，每 5 分钟）。
 *
 * <p><b>职责</b>：比对 Redis 缓存余量与 DB 的 {@code total − sold − locked}，
 * 有偏差时<b>以 DB 为准</b>覆盖 Redis 并写 {@code SET} 流水（BR-STK-009）。
 * 业务实现复用 {@link StockService#reconcile(Long)}（此前方法体已就绪但无调用方），
 * 本类只负责「调度壳 + 遍历 + 单条隔离」。
 *
 * <h3>为什么只扫 ON_SALE / SOLD_OUT</h3>
 * <p>{@code DRAFT} / {@code OFF_SHELF} 的票种不会产生新交易，其缓存应当自然过期，
 * 主动对账只会凭空刷出 {@code SET} 流水噪声，干扰真正的漂移排查。
 *
 * <h3>单票种失败不影响其余</h3>
 * <p>逐个独立 try-catch：某个票种因数据异常抛错时只记 ERROR 并继续，
 * 否则「一个坏数据」会让整轮对账全部停摆 —— 而恰恰是异常票种最需要被扫到。
 */
@Component
public class StockReconcileJob {

    private static final Logger log = LoggerFactory.getLogger(StockReconcileJob.class);

    /** 任务名，与 BUSINESS-RULES §9 表一致；锁 key = {@code biz:lock:job:stock-reconcile}。 */
    private static final String JOB_NAME = "stock-reconcile";

    /** 每批条数（§9 约定「批量分页处理，每批 ≤ 1000」）。 */
    private static final int PAGE_SIZE = 500;

    /** 锁租约：必须大于单轮预期耗时，否则任务未跑完锁先过期。 */
    private static final long LEASE_SECONDS = 120L;

    private static final List<String> RECONCILE_STATUSES =
            List.of(TicketType.STATUS_ON_SALE, TicketType.STATUS_SOLD_OUT);

    private final JobLockGuard jobLockGuard;
    private final StockService stockService;
    private final TicketTypeMapper ticketTypeMapper;

    public StockReconcileJob(JobLockGuard jobLockGuard,
                             StockService stockService,
                             TicketTypeMapper ticketTypeMapper) {
        this.jobLockGuard = jobLockGuard;
        this.stockService = stockService;
        this.ticketTypeMapper = ticketTypeMapper;
    }

    /**
     * 每 5 分钟一次；启动后延迟 30 秒再跑第一轮，避开启动期依赖未就绪（Redis / 数据源）。
     */
    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT5M")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::reconcileAll);
    }

    private JobStats reconcileAll() {
        int processed = 0;
        int failed = 0;
        int drifted = 0;
        int pageNo = 1;

        while (true) {
            // ★ 只查 id 列 + 状态过滤下推到 SQL（分页由 PaginationInnerInterceptor 改写为 LIMIT），
            //   不做「全表捞出再在 Java 里过滤」
            Page<TicketType> page = ticketTypeMapper.selectPage(
                    new Page<>(pageNo, PAGE_SIZE),
                    new LambdaQueryWrapper<TicketType>()
                            .select(TicketType::getId)
                            .in(TicketType::getStatus, RECONCILE_STATUSES));
            if (page.getRecords().isEmpty()) {
                break;
            }
            for (TicketType tt : page.getRecords()) {
                processed++;
                try {
                    StockReconcileResult result = stockService.reconcile(tt.getId());
                    if (result != null && !result.consistent()) {
                        drifted++;
                    }
                } catch (Exception ex) {
                    failed++;
                    log.error("库存对账单票种失败，已跳过继续：ticketTypeId={}", tt.getId(), ex);
                }
            }
            if (page.getRecords().size() < PAGE_SIZE) {
                break;
            }
            pageNo++;
        }

        if (drifted > 0) {
            // §9：偏差持续存在则重复告警。此处用 WARN 落日志（限频由固定周期天然提供）
            log.warn("库存对账发现漂移票种 {} 个，已以 DB 为准覆盖 Redis", drifted);
        }
        return JobStats.of(processed, failed);
    }
}
