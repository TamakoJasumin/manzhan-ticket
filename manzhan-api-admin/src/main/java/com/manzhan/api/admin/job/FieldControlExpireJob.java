package com.manzhan.api.admin.job;

import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.field.service.FieldControlService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时任务 {@code field-control-expire}：限流指令到点未解除 → {@code EXPIRED}。
 *
 * <h3>为什么必须自动置位，而不是「读到过期了就当没生效」</h3>
 * 限流指令有 {@code plan_end_time}。如果只靠读时判断，
 * 一条「16:00—17:00 限流」的指令在 17:05 仍会以「进行中」出现在首屏，
 * 负责人会以为还在限流；反过来若直接当作已解除，又可能在现场没撤岗的情况下
 * 让人按「已恢复」放行 —— 两个方向都会出事。
 *
 * <p>正确处理是：**显式置为 {@code EXPIRED}，文案写「已到期（未解除，需复核）」**，
 * 把它推进「需要人看一眼」的队列，而不是替人做判断。
 *
 * <h3>实现要点</h3>
 * <ul>
 *   <li>条件更新下推 SQL（{@code WHERE status IN (未结束) AND plan_end_time < now}），
 *       天然幂等；</li>
 *   <li>用 {@code status IN (...)} 而不是「先查后改」，避免把用户刚解除的指令
 *       覆写成「已到期」（与 {@code EventFinishService} 同款防覆写）；</li>
 *   <li>锁 {@code biz:lock:job:field-control-expire}，多实例只有一票有效。</li>
 * </ul>
 */
@Component
public class FieldControlExpireJob {

    private static final Logger log = LoggerFactory.getLogger(FieldControlExpireJob.class);
    private static final String JOB_NAME = "field-control-expire";

    private final JobLockGuard jobLockGuard;
    private final FieldControlService controlService;

    public FieldControlExpireJob(JobLockGuard jobLockGuard, FieldControlService controlService) {
        this.jobLockGuard = jobLockGuard;
        this.controlService = controlService;
    }

    /** 每分钟一次：限流是「到点就要有人知道」的事，5 分钟粒度太粗。 */
    @Scheduled(cron = "${manzhan.job.cron.field-control-expire:0 * * * * ?}")
    public void run() {
        jobLockGuard.run(JOB_NAME, this::scan);
    }

    private JobStats scan() {
        int expired = controlService.expireOverdue();
        if (expired == 0) {
            return JobStats.empty();
        }
        log.info("field-control-expire：{} 条限流指令到点未解除，已置 EXPIRED", expired);
        return JobStats.of(expired, 0);
    }
}
