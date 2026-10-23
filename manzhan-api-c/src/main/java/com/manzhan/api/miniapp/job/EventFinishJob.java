package com.manzhan.api.miniapp.job;

import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.event.service.EventFinishService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 定时任务 {@code event-finish}：到期活动自动结束（BUSINESS-RULES §9 第 4 项，每小时）。
 *
 * <p><b>流转</b>：{@code event: ON_SALE / OFF_SHELF → FINISHED}，副作用（未核销票券置
 * {@code EXPIRED}、{@code PAID} 订单批次置 {@code COMPLETED}、清 C 端浏览缓存）
 * 全部收敛在 {@link EventFinishService#finishEvent}，本类只做「分布式锁 + 周期调度 +
 * 逐活动隔离 + 执行统计」—— 与 {@link OrderTimeoutCloseJob} / {@link StockReconcileJob} 同构。
 *
 * <h3>为什么逐活动 try-catch（单条失败不影响其余）</h3>
 * <p>{@code finishEvent} 是<b>单活动一个事务</b>：某个活动因数据异常回滚时，
 * 只损失这一个活动，其余活动照常结束；失败活动下轮（1 小时后）重扫。
 * 若整批一个事务，一个坏活动会让整轮 500 个活动全部回滚 —— 而恰恰是异常活动最需要被处理。
 *
 * <h3>为什么每轮只处理 {@link EventFinishService#scanExpiredEventIds} 返回的第 1 批</h3>
 * <p>本任务会改变被扫描数据的状态（{@code ON_SALE → FINISHED}），翻页会导致结果集前移、
 * 漏掉未处理的活动（详见 {@link EventFinishService} 类注释的分页漂移说明）。
 */
@Component
public class EventFinishJob {

    private static final Logger log = LoggerFactory.getLogger(EventFinishJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:event-finish}。 */
    private static final String JOB_NAME = "event-finish";

    private final JobLockGuard jobLockGuard;
    private final EventFinishService eventFinishService;

    public EventFinishJob(JobLockGuard jobLockGuard, EventFinishService eventFinishService) {
        this.jobLockGuard = jobLockGuard;
        this.eventFinishService = eventFinishService;
    }

    /**
     * 每小时一轮；启动后延迟 30 秒再跑第一轮，避开启动期依赖未就绪（Redis / 数据源）。
     *
     * <p>总开关 {@code manzhan.job.enabled} 由 {@code SchedulingConfig} 控制：
     * shared 默认 {@code false}，仅 prod / remote 分档置 {@code true}。
     */
    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT1H")
    public void run() {
        jobLockGuard.run(JOB_NAME, this::finishBatch);
    }

    private JobStats finishBatch() {
        List<Long> expiredIds = eventFinishService.scanExpiredEventIds(
                EventFinishService.DEFAULT_BATCH_SIZE);
        if (expiredIds.isEmpty()) {
            return JobStats.empty();
        }
        int finished = 0;
        int failed = 0;
        for (Long eventId : expiredIds) {
            try {
                if (eventFinishService.finishEvent(eventId)) {
                    finished++;
                }
                // finishEvent 返回 false = 扫描后、更新前状态已被并发改变（正常竞态，不计失败）
            } catch (Exception ex) {
                failed++;
                log.error("活动结束失败，下轮重扫：eventId={}", eventId, ex);
            }
        }
        if (finished > 0 || failed > 0) {
            log.info("event-finish 本轮：到期活动={}, 结束成功={}, 失败={}",
                    expiredIds.size(), finished, failed);
        }
        return JobStats.of(finished, failed);
    }
}
