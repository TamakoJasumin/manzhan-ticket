package com.manzhan.api.admin.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.admin.entity.AdminLoginLog;
import com.manzhan.domain.admin.entity.AdminOperationLog;
import com.manzhan.domain.admin.mapper.AdminLoginLogMapper;
import com.manzhan.domain.admin.mapper.AdminOperationLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 定时任务 {@code admin-log-archive}（BUSINESS-RULES §9，每月 1 日）：
 * 归档 6 个月前的管理端操作 / 登录日志 —— <b>当前为扫描壳，不执行搬运</b>。
 *
 * <h3>🚫 为什么只扫描不搬运</h3>
 * <p>归档需要「写归档表」（{@code admin_operation_log_archive} 等），
 * 而<b>迁移基线 {@code V1__baseline.sql} 处于在途改动锁定状态，
 * 本轮严禁新增表、严禁写 migration</b>（项目纪律：已执行迁移冻结）。
 * 因此本轮只落地调度框架 + 体量观察：让「有多少日志可归档」从第一天起可见，
 * 等归档表就位后按 TODO 补齐搬运体。
 *
 * <h3>TODO（归档表落地后补齐，勿在本轮顺手建表）</h3>
 * <ol>
 *   <li>建 {@code *_archive} 归档表（列结构与主表一致 + archived_at；DDL 进新的 Flyway 版本）；</li>
 *   <li>按主键分批 {@code INSERT INTO ... SELECT} + 校验行数一致后再删主表旧数据
 *       —— §9 明确「归档不删除」是指<b>不静默丢数据</b>，搬到归档表后主表是否保留窗口
 *       由参数冻结册裁决；</li>
 *   <li>按批次幂等：已归档批次跳过（靠 archived_at / 批次号判定）。</li>
 * </ol>
 */
@Component
public class AdminLogArchiveJob {

    private static final Logger log = LoggerFactory.getLogger(AdminLogArchiveJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:admin-log-archive}。 */
    private static final String JOB_NAME = "admin-log-archive";

    private static final long LEASE_SECONDS = 120L;

    /** 归档水位：6 个月前（BUSINESS-RULES §9）。 */
    private static final int RETAIN_MONTHS = 6;

    private final JobLockGuard jobLockGuard;
    private final AdminOperationLogMapper adminOperationLogMapper;
    private final AdminLoginLogMapper adminLoginLogMapper;

    public AdminLogArchiveJob(JobLockGuard jobLockGuard,
                              AdminOperationLogMapper adminOperationLogMapper,
                              AdminLoginLogMapper adminLoginLogMapper) {
        this.jobLockGuard = jobLockGuard;
        this.adminOperationLogMapper = adminOperationLogMapper;
        this.adminLoginLogMapper = adminLoginLogMapper;
    }

    /**
     * 每月 1 日 05:00 执行（紧跟 04:00 的报表任务之后，错开峰值）。
     * <p>cron 可用 {@code manzhan.job.cron.admin-log-archive} 覆盖（测试期拉到秒级用）。
     */
    @Scheduled(cron = "${manzhan.job.cron.admin-log-archive:0 0 5 1 * ?}")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::scan);
    }

    private JobStats scan() {
        LocalDateTime cutoff = LocalDateTime.now().minusMonths(RETAIN_MONTHS);

        // ★ 只数体量，状态/时间过滤下推 SQL，不捞数据
        Long operationCount = adminOperationLogMapper.selectCount(
                new LambdaQueryWrapper<AdminOperationLog>()
                        .lt(AdminOperationLog::getOperateTime, cutoff));
        Long loginCount = adminLoginLogMapper.selectCount(
                new LambdaQueryWrapper<AdminLoginLog>()
                        .lt(AdminLoginLog::getLoginTime, cutoff));

        int operation = operationCount == null ? 0 : operationCount.intValue();
        int login = loginCount == null ? 0 : loginCount.intValue();

        if (operation == 0 && login == 0) {
            return JobStats.empty();
        }
        log.info("admin-log-archive 扫描：操作日志 {} 条、登录日志 {} 条超过 {} 个月水位（{}）—— "
                        + "归档表未建（迁移基线在途冻结，禁新表），本轮不执行搬运（见类注释 TODO）",
                operation, login, RETAIN_MONTHS, cutoff.toLocalDate());
        return JobStats.of(operation + login, 0);
    }
}
