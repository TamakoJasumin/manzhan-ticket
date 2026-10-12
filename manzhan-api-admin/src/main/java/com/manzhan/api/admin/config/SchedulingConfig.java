package com.manzhan.api.admin.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定时任务开关（管理端）。
 *
 * <p>只有 {@code manzhan.job.enabled=true} 时才启用调度。该开关在
 * {@code application-shared.yml} 默认 {@code false}，<b>只在 prod / remote 分档置 true</b>
 * （分档配置，不是改默认值），便于本地调试时统一关闭。
 *
 * <p><b>管理端已落地的任务</b>（{@code com.manzhan.api.admin.job}，2026-10-12）：
 * <ul>
 *   <li>{@code refund-retry} —— 每 5 分钟。🚫 <b>当前只有调度壳</b>：扫描
 *       {@code REFUNDING} 退款单并分类计数（可重试 / 已耗尽），
 *       <b>不调用微信退款、不置 {@code FAILED}</b> —— 两者都依赖真实支付能力，
 *       而微信支付 SDK 尚未接入。支付接入后按类注释 TODO 补齐业务体。</li>
 *   <li>{@code signup-item-close} —— 每小时。✅ <b>完整实现</b>：条件更新下推 SQL，
 *       过期报名项（DRAFT/SIGNING 且已截止）置 {@code CLOSED}，天然幂等。</li>
 *   <li>{@code admin-log-archive} —— 每月 1 日。🚫 <b>扫描壳</b>：统计超 6 个月水位的
 *       操作/登录日志体量；归档表未建（迁移基线冻结禁新表），不执行搬运。</li>
 *   <li>{@code report-precompute} —— 每日 04:00。🚫 <b>调度壳</b>：40 表基线无 report 表，
 *       无落库目标；调度与锁链路已就位，表就位后按类注释 TODO 补计算体。</li>
 * </ul>
 *
 * <p>三个 cron 类任务支持配置覆盖（{@code manzhan.job.cron.{任务名}}），
 * 默认值即 BUSINESS-RULES §9 规格 —— 测试环境可用它把触发时间拉到秒级做真实触发验收。</p>
 *
 * <p>管理端后续待落地的任务（BUSINESS-RULES.md §9）：{@code pay-reconcile}（每日 03:00）、
 * {@code refund-query}（依赖微信退款查询）。
 * 所有任务方法必须带分布式锁，统一走 {@link com.manzhan.common.redis.JobLockGuard}，
 * 锁 key 统一 {@code biz:lock:job:{任务名}}。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "manzhan.job", name = "enabled", havingValue = "true")
public class SchedulingConfig {
}
