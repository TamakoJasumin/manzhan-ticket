package com.manzhan.api.miniapp.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.manzhan.common.redis.JobLockGuard;
import com.manzhan.common.redis.JobStats;
import com.manzhan.domain.ticket.entity.Ticket;
import com.manzhan.domain.ticket.mapper.TicketMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务 {@code ticket-expire}：过期票券置为 EXPIRED（BUSINESS-RULES §9 第 3 项，每小时）。
 *
 * <p><b>流转</b>：{@code UNUSED → EXPIRED}。
 *
 * <h3>为什么这条最要紧 —— 没有它等于直接资损</h3>
 * <p>核销端只认「票存在且 {@code UNUSED}」。票券的 {@code expire_time} 在<b>出票时</b>
 * 就已写入（{@code PayService}），但如果没有任何任务把它翻成 {@code EXPIRED}，
 * 那么<b>一张过期半年的票在核销端依然是「有效票」</b> —— 场次早已结束，却仍可扫码入场。
 * 这是本次四个任务里唯一一条「不做就<b>必然</b>漏钱」的。
 *
 * <h3>幂等与并发：条件更新</h3>
 * <p>更新语句带 {@code WHERE status = 'UNUSED'}：重复执行时第二次匹配 0 行、无副作用；
 * 并发场景下（用户正在核销 / 转让）也只有一方能改成功，不会出现
 * 「已核销的票被定时任务改回 EXPIRED」这类反向覆盖。
 *
 * <h3>为什么不 while 翻页</h3>
 * <p>与 {@link OrderTimeoutCloseJob} 同理：本任务会改变被扫描数据的状态，
 * 翻页会导致结果集前移、<b>漏掉整批未处理的票</b>。每轮固定处理第 1 批（≤ 1000 条），
 * 剩余由下一轮（1 小时后）继续。
 *
 * <p><b>作用域</b>：仅门票 {@code ticket}。通行证 {@code pass} 的过期规则按 {@code valid_end}
 * 且状态机口径不同（3 值、无 USED），§9 第 3 项虽提到「同规则」，但<b>不在本次范围</b>，
 * 以免与 BR-PASS-008「核验只认身份不改状态」冲突 —— 留 TODO，不擅自实现。
 */
@Component
public class TicketExpireJob {

    private static final Logger log = LoggerFactory.getLogger(TicketExpireJob.class);

    /** 任务名，与 BUSINESS-RULES §9 一致；锁 key = {@code biz:lock:job:ticket-expire}。 */
    private static final String JOB_NAME = "ticket-expire";

    /** 每轮最多处理条数（§9 第 3 项明确「分批，每批 1000」）。 */
    private static final int BATCH_SIZE = 1000;

    /** 锁租约：10 分钟，足够消化一批，且不至于在进程崩溃后锁死太久。 */
    private static final long LEASE_SECONDS = 600L;

    private final JobLockGuard jobLockGuard;
    private final TicketMapper ticketMapper;

    public TicketExpireJob(JobLockGuard jobLockGuard, TicketMapper ticketMapper) {
        this.jobLockGuard = jobLockGuard;
        this.ticketMapper = ticketMapper;
    }

    @Scheduled(initialDelayString = "PT2M", fixedRateString = "PT1H")
    public void run() {
        jobLockGuard.run(JOB_NAME, LEASE_SECONDS, this::expireBatch);
    }

    private JobStats expireBatch() {
        // ★ 只查 id 列，状态与过期条件全部下推到 SQL
        Page<Ticket> page = ticketMapper.selectPage(
                new Page<>(1, BATCH_SIZE, false),
                new LambdaQueryWrapper<Ticket>()
                        .select(Ticket::getId)
                        .eq(Ticket::getStatus, Ticket.STATUS_UNUSED)
                        .lt(Ticket::getExpireTime, LocalDateTime.now()));
        List<Ticket> batch = page.getRecords();
        if (batch.isEmpty()) {
            return JobStats.empty();
        }

        int processed = 0;
        int failed = 0;
        for (Ticket ticket : batch) {
            processed++;
            try {
                // 条件更新：只有当前仍是 UNUSED 才会被改（幂等 + 并发安全）
                int rows = ticketMapper.update(null,
                        new LambdaUpdateWrapper<Ticket>()
                                .eq(Ticket::getId, ticket.getId())
                                .eq(Ticket::getStatus, Ticket.STATUS_UNUSED)
                                .set(Ticket::getStatus, Ticket.STATUS_EXPIRED));
                if (rows == 0) {
                    // 已被核销 / 转让 / 作废：不是失败，是本轮并发下的正常跳过
                    log.debug("票券状态已变更，跳过过期处理：ticketId={}", ticket.getId());
                }
            } catch (Exception ex) {
                failed++;
                log.error("票券置过期失败，下轮重试：ticketId={}", ticket.getId(), ex);
            }
        }
        return JobStats.of(processed, failed);
    }
}
