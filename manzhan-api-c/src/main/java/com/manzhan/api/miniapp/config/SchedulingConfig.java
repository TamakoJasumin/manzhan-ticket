package com.manzhan.api.miniapp.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务开关。
 *
 * <p>只有 {@code manzhan.job.enabled=true} 时才启用调度，本地调试不会被误触发。
 * 该开关在 {@code application-shared.yml} 默认 {@code false}，
 * <b>只在 prod / remote 分档置 true</b>（分档配置，不是改默认值）。
 *
 * <p><b>C 端已落地的任务</b>（{@code com.manzhan.api.miniapp.job}，2026-10-12）：
 * <ul>
 *   <li>{@code order-timeout-close} —— 每 1 分钟，{@code PENDING_PAY → CLOSED} + 释放库存；</li>
 *   <li>{@code ticket-expire} —— 每小时，{@code UNUSED → EXPIRED}（不做则过期票仍可核销）；</li>
 *   <li>{@code stock-reconcile} —— 每 5 分钟，以 DB 为准校正 Redis 库存缓存。</li>
 * </ul>
 * 任务归属与「必须带分布式锁」的强制要求见 docs/ARCHITECTURE.md §8 与
 * docs/BUSINESS-RULES.md §9（共 14 项，C 端侧已落地 3 项）；
 * 锁统一走 {@link com.manzhan.common.redis.JobLockGuard}，
 * 锁 key 统一 {@code biz:lock:job:{任务名}}。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "manzhan.job", name = "enabled", havingValue = "true")
public class SchedulingConfig {
}
