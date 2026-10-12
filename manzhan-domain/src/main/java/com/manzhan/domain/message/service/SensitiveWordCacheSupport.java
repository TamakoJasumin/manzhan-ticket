package com.manzhan.domain.message.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.domain.message.entity.SensitiveWord;
import com.manzhan.domain.message.mapper.SensitiveWordMapper;
import jakarta.annotation.PostConstruct;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 敏感词词表本地缓存（契约 MSG-05/06「立即刷新缓存」的落地，2026-10-12）。
 *
 * <p><b>为什么缓存</b>：词库「写极少（运营动作，一天几次）、读极频（每次 C 端发布留言都要扫描）」，
 * 是教科书级的缓存场景；且将来匹配算法升级为 Aho-Corasick 后，
 * 自动机的构建成本（遍历全词表建树，数十毫秒级）绝不允许发生在请求路径上，
 * 「构建一次、复用」天然要求缓存 —— 到那时缓存就是功能依赖而非性能优化。
 *
 * <h3>方案：本地缓存 + RTopic 广播失效 + TTL 兜底</h3>
 * <pre>
 *   读路径：scan() → getEnabledWords() → 命中直接返回（纳秒级，零网络往返）；
 *                                       miss 或超 TTL → 查库回填。
 *   写路径：管理端 importWords / updateStatus → DB 写入 → publish 刷新广播
 *           → 所有订阅实例（含发布者自身）evict 本地缓存 → 下一次 scan 重新查库。
 * </pre>
 *
 * <p><b>为什么必须 TTL 兜底</b>：Redis pub/sub 是 fire-and-forget，
 * 实例重启窗口期 / 网络抖动时消息会丢。TTL（默认 60s）保证最坏情况
 * 是「准实时生效」而非「永久不一致」，因此广播发送失败只记日志、不阻断业务。
 *
 * <p><b>跨应用</b>：api-admin（写）与 api-c（读）是两个独立进程，共享同一 Redis 与
 * 同一本 manzhan-domain —— 本组件两端都会装配、两端都订阅，
 * 保证任何一端将来新增扫描调用都不会用到脏缓存。
 * （Spring 的 ApplicationEventPublisher 仅单 JVM 内有效，故必须走 RTopic。）
 *
 * <p><b>升级预留</b>：当前缓存值是启用中词表 {@code List<SensitiveWord>}；
 * 将来上 Aho-Corasick 时只需把缓存值换成构建好的自动机对象、
 * {@link #getEnabledWords()} 换成 {@code getMatcher()} ——
 * 失效机制（evict + 广播 + TTL）完全不用动。
 */
@Component
public class SensitiveWordCacheSupport {

    private static final Logger log = LoggerFactory.getLogger(SensitiveWordCacheSupport.class);

    /**
     * 本地缓存兜底 TTL（毫秒）：pub/sub 消息丢失时的最终一致窗口。
     * 当前用常量；若运营需要调整，可后续挪到 CommonProperties 配置化。
     */
    private static final long FALLBACK_TTL_MILLIS = 60_000L;

    private final SensitiveWordMapper sensitiveWordMapper;
    private final RedissonClient redissonClient;

    /** 启用中词表快照（null = 未加载 / 已失效）。volatile 保证跨线程可见。 */
    private volatile List<SensitiveWord> cachedEnabledWords;

    /** 快照加载时间戳，配合 TTL 判断是否过期兜底 */
    private volatile long loadedAtMillis;

    public SensitiveWordCacheSupport(SensitiveWordMapper sensitiveWordMapper,
                                     RedissonClient redissonClient) {
        this.sensitiveWordMapper = sensitiveWordMapper;
        this.redissonClient = redissonClient;
    }

    /**
     * scan() 的唯一取词入口：缓存命中直接返回，miss 或超 TTL 则查库回填。
     *
     * <p>与原直查版本保持同一查询口径：只取 {@code status = ENABLED}、按 id 升序
     * （结果稳定可测）。返回的是快照引用，调用方只读、不得修改。
     */
    public List<SensitiveWord> getEnabledWords() {
        List<SensitiveWord> snapshot = cachedEnabledWords;
        if (snapshot != null && System.currentTimeMillis() - loadedAtMillis < FALLBACK_TTL_MILLIS) {
            return snapshot;
        }
        synchronized (this) {
            // 双重检查：等锁期间可能已被其他线程（或广播 evict 后）重建
            if (cachedEnabledWords == null
                    || System.currentTimeMillis() - loadedAtMillis >= FALLBACK_TTL_MILLIS) {
                cachedEnabledWords = sensitiveWordMapper.selectList(
                        new LambdaQueryWrapper<SensitiveWord>()
                                .eq(SensitiveWord::getStatus, SensitiveWord.STATUS_ENABLED)
                                .orderByAsc(SensitiveWord::getId));
                loadedAtMillis = System.currentTimeMillis();
            }
            return cachedEnabledWords;
        }
    }

    /** 失效本地缓存（收到广播 / 发布者自身写库后调用）；下一次读取触发重新查库。 */
    public void evict() {
        cachedEnabledWords = null;
    }

    /**
     * 启动时订阅词库变更广播。api-admin 与 api-c 两端都会装配本组件，
     * 因此两端实例都注册监听 —— 写端自身也能及时失效。
     */
    @PostConstruct
    public void subscribeRefresh() {
        redissonClient.getTopic(RedisPrefix.BIZ_SENSITIVE_REFRESH_TOPIC)
                .addListener(String.class, (channel, msg) -> {
                    evict();
                    log.info("敏感词缓存已刷新（收到广播 {}）：{}", RedisPrefix.BIZ_SENSITIVE_REFRESH_TOPIC,
                            msg == null ? "" : msg);
                });
    }
}
