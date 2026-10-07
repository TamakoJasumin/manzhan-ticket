package com.manzhan.api.miniapp.security;

import com.manzhan.api.miniapp.error.CExtraErrorCode;
import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * C 端限流组件（Redis 固定窗口计数，{@code c:limit:{scene}:{dim}}）。
 *
 * <p>阈值超限抛 {@code 40004}（HTTP 429），与契约 §3.1 一致。
 * 固定窗口在窗口边界处允许 2 倍瞬时流量，对「防刷」场景足够；
 * 若后续需要更平滑的整形再升级为令牌桶（组件签名不变）。
 *
 * <p>dim（维度值）由调用方拼接，通常是 userId / openid / eventId：
 * <pre>{@code
 * rateLimitSupport.check("msg:publish:" + eventId, String.valueOf(userId), 3, Duration.ofMinutes(5));
 * }</pre>
 */
@Component
public class RateLimitSupport {

    private final StringRedisTemplate redisTemplate;

    public RateLimitSupport(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 校验并计数；超限抛 {@code 40004}。
     *
     * @param scene  场景名（如 {@code wx-login} / {@code msg:publish:{eventId}}）
     * @param dim    维度值（userId / openid / IP）
     * @param limit  窗口内最大次数
     * @param window 窗口时长
     */
    public void check(String scene, String dim, int limit, Duration window) {
        if (exceeded(scene, dim, limit, window)) {
            throw new BizException(CExtraErrorCode.RATE_LIMITED);
        }
    }

    /**
     * 非抛异常版（需要自定义超限行为时使用）。
     *
     * @return true = 已超限
     */
    public boolean exceeded(String scene, String dim, int limit, Duration window) {
        String key = RedisPrefix.C_LIMIT + scene + ":" + dim;
        Long count = redisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            // 首次计数才设置过期：窗口从第一次访问起算
            redisTemplate.expire(key, window);
        }
        return count != null && count > limit;
    }
}
