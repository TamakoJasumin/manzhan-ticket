package com.manzhan.common.redis;

import com.manzhan.common.constant.RedisPrefix;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 定时任务的分布式锁守卫（BUSINESS-RULES §9「通用实现约定」）。
 *
 * <p>职责：加锁 → 执行业务 → {@code finally} 释放锁，并统一记录执行日志
 * （任务名、处理条数、失败条数、耗时），让每个任务只需关心业务本身。
 *
 * <h3>为什么用 Redisson {@code RLock} 而不是自己 SETNX + 删键</h3>
 * <ol>
 *   <li><b>释放锁必须校验持有者</b>：本机 Redis 是 <b>5.0.14</b>，
 *       {@code RedisTemplate#getAndDelete()} 底层是 {@code GETDEL}，<b>6.2 才引入</b>，
 *       在本机 100% 抛异常；而「先 GET 再 DEL」的裸实现存在
 *       <b>误删他人锁</b>的经典竞态（自己的锁超时后被别人抢到，再 DEL 就删了别人的）。
 *       Redisson 的 {@code unlock()} 内部用 <b>Lua 脚本比对持有者</b>再删，天然正确。</li>
 *   <li><b>看门狗 / 租约</b>：{@code tryLock(wait, lease, unit)} 明确指定 lease time，
 *       进程被 kill 也不会把锁永久留在 Redis 里。</li>
 * </ol>
 *
 * <h3>拿不到锁时怎么办</h3>
 * <p>{@code waitTime = 0}：<b>不排队、不重试</b>，拿不到锁立刻跳过本轮。
 * 定时任务是周期性的，下一轮自然会再跑；排队等待只会让多个实例的执行时间点互相挤压，
 * 且掩盖「上一轮还没跑完」这个真正需要被发现的问题。
 *
 * <h3>Redis 不可用时的降级</h3>
 * <p>锁拿不到（含 Redis 连不上）一律<b>跳过本轮，绝不无锁硬跑</b> ——
 * 定时任务跑的是状态机流转，无锁并发跑会造成重复关单 / 重复回滚库存。
 * 参考 {@code StockService#readCache} 的降级范式：降级<b>不等于</b>放宽约束，
 * 而是「这一轮不做事，下一轮再来」。
 */
public class JobLockGuard {

    private static final Logger log = LoggerFactory.getLogger(JobLockGuard.class);

    private final RedissonClient redissonClient;

    public JobLockGuard(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    /**
     * 在分布式锁保护下执行一轮任务。
     *
     * @param jobName     任务名（与 BUSINESS-RULES §9 表一致，如 {@code order-timeout-close}）
     * @param leaseSeconds 锁租约（秒）。必须<b>大于</b>单轮任务的预期耗时，
     *                     否则任务还没跑完锁就过期，其他实例会并发进来
     * @param task        业务体，返回本轮统计；抛异常时按「失败 1 条」记录，不影响后续轮次
     * @return 本轮统计（被跳过时 {@link JobStats#skip()}）
     */
    public JobStats run(String jobName, long leaseSeconds, Supplier<JobStats> task) {
        long startAt = System.currentTimeMillis();
        RLock lock = redissonClient.getLock(RedisPrefix.jobLock(jobName));
        boolean locked = false;
        try {
            locked = lock.tryLock(0, leaseSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("定时任务被中断，跳过本轮：job={}", jobName);
            return JobStats.skip();
        } catch (RuntimeException ex) {
            // Redis 不可用 / Redisson 连接异常：降级为「本轮不做」，绝不无锁硬跑
            log.warn("定时任务跳过本轮：分布式锁不可用（Redis 异常）—— job={}, err={}",
                    jobName, ex.toString());
            return JobStats.skip();
        }

        if (!locked) {
            log.info("定时任务跳过本轮：未获取到锁（上一轮仍在运行或其他实例持有）—— job={}", jobName);
            return JobStats.skip();
        }

        try {
            JobStats stats = task.get();
            log.info("定时任务完成：job={}, 处理={}, 失败={}, 耗时={}ms",
                    jobName, stats.processed(), stats.failed(), System.currentTimeMillis() - startAt);
            return stats;
        } catch (Exception ex) {
            log.error("定时任务执行异常：job={}, 耗时={}ms", jobName,
                    System.currentTimeMillis() - startAt, ex);
            return JobStats.of(0, 1);
        } finally {
            // ★ 只释放自己持有的锁：Redisson 的 unlock 内部用 Lua 比对持有者，
            //   不会出现「自己的锁已超时、误删他人锁」
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }
}
