package com.manzhan.api.miniapp.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务开关。
 *
 * <p>本检查点没有任何 {@code @Scheduled} 方法，这里先把开关落下来：
 * 只有 {@code manzhan.job.enabled=true} 时才启用调度，本地调试不会被误触发。
 *
 * <p>任务归属与「必须带分布式锁」的强制要求见 docs/ARCHITECTURE.md §8：
 * C 端负责超时关单、票券过期、报名进度推送，锁 key 统一 {@code biz:lock:job:{任务名}}。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "manzhan.job", name = "enabled", havingValue = "true")
public class SchedulingConfig {
}
