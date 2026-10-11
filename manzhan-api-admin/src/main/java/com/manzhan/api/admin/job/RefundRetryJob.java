package com.manzhan.api.admin.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.order.entity.RefundApply;
import com.manzhan.domain.order.mapper.RefundApplyMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时任务 {@code refund-retry}：退款重试的<b>调度壳</b>（BUSINESS-RULES §9 第 8 项，每 5 分钟）。
 *
 * <h3>🚫 本类只做「扫描 + 分类 + 日志」，不执行任何退款动作</h3>
 * <p>真正的重试动作需要调用微信退款接口，而<b>微信支付 SDK 尚未接入</b>
 * （{@code manzhan.wx.provider} 默认 {@code stub}，pom 中 wechatpay 依赖 0 命中）。
 * 因此本轮工作<b>只把调度框架与状态扫描落地</b>，业务体留空：
 * <ul>
 *   <li>不调用真实退款接口；</li>
 *   <li>不把 {@code REFUNDING} 置为 {@code FAILED} —— 该流转的判定依据是
 *       「重试已耗尽」，同样依赖真实退款结果，留待支付接入时一并实现；</li>
 *   <li>只输出「可重试 / 已耗尽」两个计数，让支付接入前就能观察到积压规模。</li>
 * </ul>
 *
 * <h3>TODO（支付接入后补齐，勿在本轮顺手实现）</h3>
 * <ol>
 *   <li>对 {@code retryable} 的单据调用微信退款（以 {@code out_refund_no} 幂等），
 *       成功后置 {@code REFUNDED} 并回滚库存；失败 {@code retry_count += 1} 并写 {@code fail_reason}；
 *       退避间隔 5 / 15 / 60 分钟（BR-REF-020）。</li>
 *   <li>对 {@code exhausted}（{@code retry_count >= refund.max_retry}，默认 3）的单据
 *       用条件更新 {@code WHERE status='REFUNDING'} 置 {@code FAILED}，
 *       使其进入管理端「退款失败待处理」视图并告警。</li>
 * </ol>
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

    public RefundRetryJob(JobLockGuard jobLockGuard, RefundApplyMapper refundApplyMapper) {
        this.jobLockGuard = jobLockGuard;
        this.refundApplyMapper = refundApplyMapper;
    }

    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT5M")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::scan);
    }

    private JobStats scan() {
        // ★ 只查 id 与 retry_count，状态过滤下推到 SQL
        Page<RefundApply> page = refundApplyMapper.selectPage(
                new Page<>(1, BATCH_SIZE, false),
                new LambdaQueryWrapper<RefundApply>()
                        .select(RefundApply::getId, RefundApply::getRetryCount)
                        .eq(RefundApply::getStatus, RefundApply.STATUS_REFUNDING));

        int retryable = 0;
        int exhausted = 0;
        for (RefundApply apply : page.getRecords()) {
            int used = apply.getRetryCount() == null ? 0 : apply.getRetryCount();
            if (used < DEFAULT_MAX_RETRY) {
                retryable++;
            } else {
                exhausted++;
            }
        }

        if (retryable == 0 && exhausted == 0) {
            return JobStats.empty();
        }
        // ★ 明确记录「扫描到但未执行」，避免日志看起来像任务跑过了、实际什么都没做
        log.info("refund-retry 扫描：可重试 {} 条、重试已耗尽 {} 条 —— "
                        + "因微信支付未接入，本轮不执行实际退款，也不置 FAILED（见类注释 TODO）",
                retryable, exhausted);
        return JobStats.of(retryable + exhausted, 0);
    }
}
