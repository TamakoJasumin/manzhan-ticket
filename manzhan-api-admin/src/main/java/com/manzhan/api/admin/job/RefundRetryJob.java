package com.manzhan.api.admin.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import com.manzhan.domain.order.service.RefundExecuteService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务 {@code refund-retry}：退款执行与重试（BUSINESS-RULES §9 第 8 项，每 5 分钟）。
 *
 * <h3>★ 2026-10-14：从「调度壳」变为<b>真实执行体</b></h3>
 * <p>此前本类只扫描计数、不执行任何动作（因为微信支付 SDK 未接入）。
 * 现已接入 SDK 并补上 {@link RefundExecuteService}，本任务负责两件事：
 *
 * <ol>
 *   <li><b>兜底执行</b> {@code APPROVED}：终审通过后的快路径是 afterCommit 立即执行，
 *       但若进程崩溃、线程池拒绝等导致漏跑，单据会停在 APPROVED。本任务扫到后补执行，
 *       保证「审批通过 = 一定会退款」。</li>
 *   <li><b>重试</b> {@code REFUNDING}：上次执行失败（网络抖动、微信报错）或微信异步
 *       受理中（PROCESSING），都由本任务再次驱动。</li>
 * </ol>
 *
 * <h3>重试耗尽 → FAILED</h3>
 * <p>{@code REFUNDING} 且 {@code retry_count >= refund.max_retry}（默认 3）的单据，
 * 用<b>条件更新</b> {@code WHERE status='REFUNDING'} 置为 {@code FAILED}，
 * 使其进入管理端「退款失败待处理」视图，由财务人工处置（{@code REF06 failTerminate}）。
 * 条件更新是必要的：并发场景下 {@link RefundExecuteService} 可能刚把它推到 REFUNDED，
 * 无条件更新会把一笔已成功的退款改写成失败。
 *
 * <p><b>退避策略</b>：当前按任务固定节奏（5 分钟）重试，未实现 5/15/60 分钟的阶梯退避
 * （BR-REF-020）。理由是退款接口本身幂等且微信侧有频率保护，阶梯退避属于优化而非正确性需求；
 * 待真实退款量上来后再评估。
 */
@Component
public class RefundRetryJob {

    private static final Logger log = LoggerFactory.getLogger(RefundRetryJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:refund-retry}。 */
    private static final String JOB_NAME = "refund-retry";

    /** 扫描上限（每批 ≤ 1000）。 */
    private static final int BATCH_SIZE = 1000;

    /** {@code refund.max_retry} 默认 3（BUSINESS-RULES §10 第 13 项）。 */
    private static final int DEFAULT_MAX_RETRY = 3;

    private static final long LEASE_SECONDS = 120L;

    private final JobLockGuard jobLockGuard;
    private final RefundApplyMapper refundApplyMapper;
    private final RefundExecuteService refundExecuteService;

    public RefundRetryJob(JobLockGuard jobLockGuard,
                          RefundApplyMapper refundApplyMapper,
                          RefundExecuteService refundExecuteService) {
        this.jobLockGuard = jobLockGuard;
        this.refundApplyMapper = refundApplyMapper;
        this.refundExecuteService = refundExecuteService;
    }

    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT5M")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::scan);
    }

    private JobStats scan() {
        // 只取判定所需字段（状态过滤下推到 SQL）。
        // 按 updated_at 升序：优先处理积压最久的单据，避免新单插队导致老单饿死。
        Page<RefundApply> page = refundApplyMapper.selectPage(
                new Page<>(1, BATCH_SIZE, false),
                new LambdaQueryWrapper<RefundApply>()
                        .select(RefundApply::getId, RefundApply::getStatus, RefundApply::getRetryCount)
                        .in(RefundApply::getStatus, List.of(
                                RefundApply.STATUS_APPROVED,
                                RefundApply.STATUS_REFUNDING))
                        .orderByAsc(RefundApply::getUpdatedAt));

        int executed = 0;
        int exhausted = 0;
        int failed = 0;
        for (RefundApply apply : page.getRecords()) {
            int used = apply.getRetryCount() == null ? 0 : apply.getRetryCount();

            // 重试耗尽：只有已经在执行中（REFUNDING）的单才判耗尽；
            // APPROVED 是「待执行」不是「重试过」，不该被计入。
            if (RefundApply.STATUS_REFUNDING.equals(apply.getStatus()) && used >= DEFAULT_MAX_RETRY) {
                exhausted++;
                if (markFailed(apply.getId())) {
                    failed++;
                }
                continue;
            }

            try {
                refundExecuteService.execute(apply.getId());
                executed++;
            } catch (Exception ex) {
                // 单个单据异常不能中断整批：记录后继续
                log.error("退款重试执行异常，跳过该单：refundId={}", apply.getId(), ex);
            }
        }

        if (executed == 0 && exhausted == 0) {
            return JobStats.empty();
        }
        log.info("refund-retry 完成：驱动执行 {} 条、重试耗尽 {} 条（其中置 FAILED {} 条）",
                executed, exhausted, failed);
        return JobStats.of(executed + exhausted, failed);
    }

    /**
     * 重试耗尽 → 条件更新置 {@code FAILED}。
     *
     * @return 是否真的更新成功（影响行数 &gt; 0）
     */
    private boolean markFailed(Long refundId) {
        int rows = refundApplyMapper.update(null, new LambdaUpdateWrapper<RefundApply>()
                .eq(RefundApply::getId, refundId)
                // 条件更新：并发下可能已被 RefundExecuteService 推到 REFUNDED，不能覆盖
                .eq(RefundApply::getStatus, RefundApply.STATUS_REFUNDING)
                .set(RefundApply::getStatus, RefundApply.STATUS_FAILED)
                .set(RefundApply::getUpdatedAt, LocalDateTime.now()));
        if (rows > 0) {
            log.error("退款重试耗尽，置为 FAILED 待人工处置：refundId={}", refundId);
            return true;
        }
        return false;
    }
}
