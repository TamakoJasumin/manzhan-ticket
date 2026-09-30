package com.manzhan.api.admin.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务开关（管理端）。
 *
 * <p>本检查点无任何 {@code @Scheduled} 方法。开关先行，便于本地调试时统一关闭。
 *
 * <p>管理端负责的任务（ARCHITECTURE.md §8）：微信支付对账（每日 03:00）、
 * 报表预计算（每日 04:00）、操作日志归档（每月 1 日）。
 * 所有任务方法必须带分布式锁，锁 key 统一 {@code biz:lock:job:{任务名}}。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "manzhan.job", name = "enabled", havingValue = "true")
public class SchedulingConfig {
}
