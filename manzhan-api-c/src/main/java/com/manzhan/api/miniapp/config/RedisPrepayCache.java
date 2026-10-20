package com.manzhan.api.miniapp.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.domain.order.entity.Order;
import com.manzhan.domain.order.model.PrepayView;
import com.manzhan.domain.order.service.PayNotifyProperties;
import com.manzhan.domain.order.service.PayService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 预支付参数缓存的 <b>Redis 实现</b>（C 端注入给 {@link PayService}）。
 *
 * <h3>★ 2026-10-14：把「死代码」接上</h3>
 * <p>{@code PayService} 早已定义 {@code PrepayCache} 接口与 {@code setPrepayCache} 注入点，
 * 但<b>全项目没有任何地方调用过它</b>，也没有任何实现类 ——
 * 结果是 {@code prepayCache} 恒为 {@code null}，每次 {@code prepay} 都重新调微信统一下单。
 * 本类补上实现，接口设计意图（缓存放 Web 层、domain 只表达意图）得以落地。
 *
 * <h3>为什么缓存 key 在 C 端命名空间</h3>
 * <p>key 为 {@code c:pay:prepay:{orderId}}（Part G 约定）。domain 层没有 Redis 依赖，
 * 由本类（api-c）持有具体的 key 与序列化格式，避免两端各写一份而漂移。
 *
 * <h3>三个刻意的容错取舍</h3>
 * <ol>
 *   <li><b>缓存故障绝不阻塞下单</b>：读失败返回 {@code null}（降级为重新统一下单），
 *       写失败仅记日志。缓存是优化项，不是正确性依赖。</li>
 *   <li><b>TTL 取订单 {@code expire_time}</b>：订单一旦过期（超时关单），
 *       缓存的 prepay 参数也就没有意义了；用订单自身的生命周期做 TTL 最贴合业务，
 *       不需要额外常量，也不会出现「订单关了、缓存还在」的错配。</li>
 *   <li><b>受配置开关控制</b>：{@code manzhan.pay.prepay-cache-enabled=false} 时
 *       进出都直接跳过，便于排查「缓存导致的问题」。</li>
 * </ol>
 */
@Component
public class RedisPrepayCache implements PayService.PrepayCache {

    private static final Logger log = LoggerFactory.getLogger(RedisPrepayCache.class);

    /** C 端命名空间的预支付参数缓存前缀。 */
    private static final String KEY_PREFIX = "c:pay:prepay:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final PayNotifyProperties payNotifyProperties;

    public RedisPrepayCache(StringRedisTemplate redisTemplate,
                            ObjectMapper objectMapper,
                            PayNotifyProperties payNotifyProperties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.payNotifyProperties = payNotifyProperties;
    }

    @Override
    public PrepayView get(Order order) {
        if (!enabled() || order == null || order.getId() == null) {
            return null;
        }
        try {
            String raw = redisTemplate.opsForValue().get(keyOf(order));
            if (raw == null || raw.isBlank()) {
                return null;
            }
            return objectMapper.readValue(raw, PrepayView.class);
        } catch (Exception ex) {
            // 反序列化失败（格式变更）/ Redis 抖动：降级为「无缓存」。
            // 注意这里**不能**把异常抛出去 —— 缓存坏了不该让用户买不了票。
            log.warn("读取预支付缓存失败，降级为重新统一下单：orderId={}", order.getId(), ex);
            return null;
        }
    }

    @Override
    public void put(Order order, PrepayView view) {
        if (!enabled() || order == null || order.getId() == null || view == null) {
            return;
        }
        long ttl = ttlSeconds(order);
        if (ttl <= 0) {
            // 订单已过期或没有 expire_time：不缓存（缓存了也活不过一次请求）
            return;
        }
        try {
            redisTemplate.opsForValue().set(keyOf(order),
                    objectMapper.writeValueAsString(view), Duration.ofSeconds(ttl));
        } catch (Exception ex) {
            log.warn("写入预支付缓存失败（不影响本次下单）：orderId={}", order.getId(), ex);
        }
    }

    // ==================== 内部 ====================

    private boolean enabled() {
        return payNotifyProperties == null || payNotifyProperties.isPrepayCacheEnabled();
    }

    private static String keyOf(Order order) {
        return KEY_PREFIX + order.getId();
    }

    /** TTL 到订单 {@code expire_time}；已过期或无该字段返回 0（表示不缓存）。 */
    private static long ttlSeconds(Order order) {
        LocalDateTime expire = order.getExpireTime();
        if (expire == null) {
            return 0L;
        }
        return Duration.between(LocalDateTime.now(), expire).getSeconds();
    }
}
