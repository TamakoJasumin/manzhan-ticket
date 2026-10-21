package com.manzhan.api.miniapp.job;

import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.ticket.service.TransferService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时任务 {@code transfer-expire}：超时未领取的转让单自动失效（BUSINESS-RULES §9 第 6 项，每 10 分钟）。
 *
 * <p><b>流转</b>：{@code transfer_record: PENDING → EXPIRED}，原<b>票券</b>回退
 * {@code TRANSFERRING → UNUSED}（二维码解冻，可再次核销 / 再次发起转让）。
 *
 * <h3>没有它会怎样（本任务的存在理由）</h3>
 * <p>{@link TransferService#expireOverdue} 早已写好并声明「由定时任务 {@code transfer-expire} 调用」，
 * 但调度壳一直缺位，后果是 <b>PENDING 转让单永远不会自动翻 EXPIRED</b>：
 * 原票券停在 {@code TRANSFERRING}（二维码冻结、不可核销），
 * 用户不主动取消（API-C-111）票就<b>卡死</b>在转让中。
 * 小程序端「转让码 24 小时内有效，过期自动失效」的文案也随之落空 ——
 * {@code claim()} 的 {@code expire_time} 校验只挡住「过期后领取」，挡不住状态永不翻转。
 *
 * <h3>★ 为什么业务逻辑在 Service、本类只做调度壳</h3>
 * <p>一次失效要做三件事：条件翻转让单、回退票券（{@code cancelTransferring} 自带
 * {@code WHERE status='TRANSFERRING'} 保护）、处理与领取的并发竞态。这些是领域规则，
 * 归 {@link TransferService#expireOverdue}（可被其他入口复用）；
 * 本类与 {@link OrderTimeoutCloseJob} / {@link StockReconcileJob} 同构，
 * 只负责「分布式锁 + 周期调度 + 执行统计」。
 *
 * <h3>频率与批量口径</h3>
 * <p>§9 第 6 项定为每 10 分钟：转让有效期默认 24 小时（{@code transfer.expire_hours}），
 * 失效延迟 ≤ 10 分钟对用户无感。每轮固定处理第 1 批（≤ 200 条，约 1200 单/小时的消化能力），
 * 剩余由下一轮继续 —— <b>刻意不翻页</b>：本任务会改变被扫描数据的状态，
 * {@code pageNo++} 翻页会让已处理的行跌出结果集、整批前移，从而<b>漏掉未处理的单</b>
 * （与 {@link TicketExpireJob} 同款分页漂移，见其 Javadoc）。
 */
@Component
public class TransferExpireJob {

    private static final Logger log = LoggerFactory.getLogger(TransferExpireJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:transfer-expire}。 */
    private static final String JOB_NAME = "transfer-expire";

    private final JobLockGuard jobLockGuard;
    private final TransferService transferService;

    public TransferExpireJob(JobLockGuard jobLockGuard, TransferService transferService) {
        this.jobLockGuard = jobLockGuard;
        this.transferService = transferService;
    }

    /**
     * 每 10 分钟一轮；启动后延迟 30 秒再跑第一轮，避开启动期依赖未就绪（Redis / 数据源）。
     *
     * <p>总开关 {@code manzhan.job.enabled} 由 {@code SchedulingConfig} 控制：
     * shared 默认 {@code false}，仅 prod / remote 分档置 {@code true}。
     */
    @Scheduled(initialDelayString = "PT30S", fixedRateString = "PT10M")
    public void run() {
        jobLockGuard.run(JOB_NAME, this::expireBatch);
    }

    private JobStats expireBatch() {
        int expired = transferService.expireOverdue();
        // 全部单子都在并发下已被领取 / 取消时也是 0 —— 与「本轮被跳过」是两回事，
        // 这里区分 empty() 只是为了日志可读，统计语义无差异
        return expired == 0 ? JobStats.empty() : JobStats.of(expired, 0);
    }
}
