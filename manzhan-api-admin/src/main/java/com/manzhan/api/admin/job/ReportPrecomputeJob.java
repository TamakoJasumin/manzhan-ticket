package com.manzhan.api.admin.job;

import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时任务 {@code report-precompute}（BUSINESS-RULES §9，每日 04:00）：
 * 销售日报 / 场次报表预计算落库 —— <b>当前为调度壳，不执行计算</b>。
 *
 * <h3>🚫 为什么只落调度壳</h3>
 * <p>预计算需要「结果落库表」（{@code report_daily} / {@code report_session} 之类，
 * BUSINESS-RULES §9 ADM-M01/M02），而当前 40 表基线中<b>不存在任何 report 表</b>；
 * 且<b>迁移基线 {@code V1__baseline.sql} 处于在途改动锁定状态，
 * 本轮严禁新增表、严禁写 migration</b>。无落库目标的预计算无处可写，
 * 强行实现只能产出一个假完成度（项目纪律：「验过才算完成」）。
 *
 * <p>本轮的价值：调度框架、分布式锁、{@code manzhan.job.enabled} 分档开关
 * 全部就位并真实触发过 —— 表就位后补计算体是纯增量，不动骨架。
 *
 * <h3>TODO（报表表落地后补齐，勿在本轮顺手建表）</h3>
 * <ol>
 *   <li>建 {@code report_daily} / {@code report_session}（列结构与 ADM-M01/M02 对齐，
 *       {@code (report_type, stat_date)} 唯一键；DDL 进新的 Flyway 版本）；</li>
 *   <li>按 §9 规格：按 {@code (报表类型, 统计日)} upsert，失败重试 1 次，
 *       缺失日报次日回补；</li>
 *   <li>数据源：order / ticket / refund 既有聚合查询收敛为 domain 层 service，
 *       本 Job 只负责调度与锁。</li>
 * </ol>
 */
@Component
public class ReportPrecomputeJob {

    private static final Logger log = LoggerFactory.getLogger(ReportPrecomputeJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:report-precompute}。 */
    private static final String JOB_NAME = "report-precompute";

    private static final long LEASE_SECONDS = 120L;

    private final JobLockGuard jobLockGuard;

    public ReportPrecomputeJob(JobLockGuard jobLockGuard) {
        this.jobLockGuard = jobLockGuard;
    }

    /**
     * 每日 04:00 执行（业务低峰）。
     * <p>cron 可用 {@code manzhan.job.cron.report-precompute} 覆盖（测试期拉到秒级用）。
     */
    @Scheduled(cron = "${manzhan.job.cron.report-precompute:0 0 4 * * ?}")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::scan);
    }

    private JobStats scan() {
        // 报表落库表未建（40 表基线无 report 表），本轮无可计算目标。
        // 刻意输出一行明确语义的日志：证明调度 + 锁链路真实触发过，
        // 避免「日志看起来像任务跑了、实际什么都没做」（与 RefundRetryJob 同一口径）。
        log.info("report-precompute 调度壳触发：报表落库表未建（迁移基线在途冻结，禁新表），"
                + "本轮不执行预计算（见类注释 TODO）");
        return JobStats.empty();
    }
}
