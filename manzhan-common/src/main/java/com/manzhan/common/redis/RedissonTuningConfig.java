package com.manzhan.common.redis;

import org.redisson.config.SingleServerConfig;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;

/**
 * Redisson 连接参数加固（单机形态）。
 *
 * <p>写在 manzhan-common 并经 {@code AutoConfiguration.imports} 自注册：C 端与管理端
 * 都要生效，而两端的 {@code @ComponentScan} 范围不同，走自动配置才不会被扫描边界漏掉。
 *
 * <h3>为什么需要这一层</h3>
 * <p>2026-11-03 线上事故：{@code api-admin-012} 报
 * <pre>
 * org.redisson.client.WriteRedisConnectionException: Unable to write command into connection!
 *   command: (SET) params: [admin:captcha:{uuid}, "0249", PX, 300000] after 4 of 4 retry attempts
 * </pre>
 * 验证码写不进 Redis → 登录页 500（走网关时表现为 20 秒以上挂起再超时）。
 *
 * <p>该报错的语义是「连接已建立但不可写」（half-open：对端静默回收了 TCP 连接，
 * 客户端未收到 FIN/RST），而不是「连不上」。触发条件通常是云 Redis 的代理/NAT
 * 回收空闲连接、实例主从切换，或发布时新旧版本并存导致连接数瞬时翻倍。
 *
 * <h3>三处调整与理由</h3>
 * <ol>
 *   <li><b>收敛连接池</b>：Redisson 默认 {@code minimumIdle=24 / pool=64 / sub=50}，
 *       单 JVM 最多约 114 条连接；一次发布新旧两版并存即翻倍，把云 Redis 代理打疼后
 *       它会更频繁地回收连接，形成「越发布越容易坏」的正反馈。本系统峰值 QPS 不过千，
 *       4/16/8 已远超所需。</li>
 *   <li><b>快速失败</b>：默认 {@code timeout=3000ms + retryAttempts=3}，一次失败要
 *       挂 12 秒以上，HTTP 请求先被网关/浏览器判超时，用户只看到「一直转圈」。
 *       降到 1500ms × 2 次 ≈ 4.5 秒，错误能快速浮出并被 503 处理器接住。</li>
 *   <li><b>显式探活</b>：{@code pingConnectionInterval} 3.52.0 默认已是 30s，这里显式
 *       写出防止将来被人改回 0；配合 {@code keepAlive} 让半开连接在下一次写之前就被发现。</li>
 * </ol>
 *
 * <p><b>不做的事</b>：不改 {@code database}、地址、密码等连接目标参数 —— 那些属于
 * profile / 环境变量，改在这里会让「配置从哪来」变得不可追踪。
 */
@AutoConfiguration
@ConditionalOnClass(RedissonAutoConfigurationCustomizer.class)
public class RedissonTuningConfig {

    private static final Logger log = LoggerFactory.getLogger(RedissonTuningConfig.class);

    /** 连接池下限：保证低峰有可用连接，又不至于长期占着大量空闲连接。 */
    private static final int MIN_IDLE = 4;

    /** 连接池上限：峰值 QPS 千级以内足够。 */
    private static final int POOL_SIZE = 16;

    /** 订阅连接池：本系统只有字典/敏感词两个 RTopic，8 条绰绰有余。 */
    private static final int SUB_POOL_SIZE = 8;

    /** 单条命令超时：必须明显小于网关超时，避免请求挂死。 */
    private static final int COMMAND_TIMEOUT_MS = 1_500;

    /** 重试次数：2 次（含首次共 3 次尝试），约 4.5 秒内必定出结果。 */
    private static final int RETRY_ATTEMPTS = 2;

    private static final int RETRY_INTERVAL_MS = 800;

    private static final int CONNECT_TIMEOUT_MS = 3_000;

    /** 空闲连接探活间隔（Redisson 默认值即 30s，显式写出）。 */
    private static final int PING_INTERVAL_MS = 30_000;

    /** 空闲连接回收阈值：小于云 Redis / 代理的静默回收时间，避免用到半开连接。 */
    private static final int IDLE_TIMEOUT_MS = 300_000;

    @Bean
    public RedissonAutoConfigurationCustomizer manzhanRedissonCustomizer() {
        return config -> {
            // 集群/哨兵形态不套用单机参数：不同形态的池化语义不同，硬套会引发误判
            if (!config.isSingleConfig()) {
                return;
            }
            SingleServerConfig single = config.useSingleServer();
            single.setConnectionMinimumIdleSize(MIN_IDLE);
            single.setConnectionPoolSize(POOL_SIZE);
            single.setSubscriptionConnectionPoolSize(SUB_POOL_SIZE);
            single.setTimeout(COMMAND_TIMEOUT_MS);
            single.setRetryAttempts(RETRY_ATTEMPTS);
            single.setRetryInterval(RETRY_INTERVAL_MS);
            single.setConnectTimeout(CONNECT_TIMEOUT_MS);
            single.setPingConnectionInterval(PING_INTERVAL_MS);
            single.setKeepAlive(true);
            single.setTcpNoDelay(true);
            single.setIdleConnectionTimeout(IDLE_TIMEOUT_MS);
            log.info("Redisson 连接参数已加固：pool={} minIdle={} sub={} timeout={}ms retry={} ping={}ms idle={}ms",
                    POOL_SIZE, MIN_IDLE, SUB_POOL_SIZE, COMMAND_TIMEOUT_MS, RETRY_ATTEMPTS,
                    PING_INTERVAL_MS, IDLE_TIMEOUT_MS);
        };
    }
}
