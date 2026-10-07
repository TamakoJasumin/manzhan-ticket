package com.manzhan.api.miniapp.security;

import com.manzhan.common.constant.RedisPrefix;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * C 端幂等去重组件（请求头 {@code X-Idempotency-Key}）。
 *
 * <p>Redis SET NX 实现通用「首次占位」语义，各场景共用同一把钥匙结构
 * {@code c:idem:{scene}:{userId}:{key}}，TTL 按场景配置（Part G）：
 * 下单 24h、留言 1h、报名 10min。命中即视为重复请求，由调用方决定
 * 返回首次结果还是 40005 提示。
 *
 * <p>用法（Controller / Service 均可，属于 Web 层横切组件）：
 * <pre>{@code
 * if (!idempotencySupport.tryAcquire("order", userId, idemKey, Duration.ofHours(24))) {
 *     throw new BizException(CExtraErrorCode.DUPLICATE_REQUEST);
 * }
 * // ... 业务执行失败时 release 归还占位，允许客户端原键重试
 * }</pre>
 */
@Component
public class IdempotencySupport {

    private final StringRedisTemplate redisTemplate;

    public IdempotencySupport(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String key(String scene, Long userId, String idemKey) {
        return RedisPrefix.C_IDEM + scene + ":" + userId + ":" + idemKey;
    }

    /**
     * 尝试占位幂等键（原子）。
     *
     * @param scene   场景名（order / msg / signup …，仅允许小写字母数字）
     * @param userId  用户 ID（幂等键按用户隔离，防止跨用户误命中）
     * @param idemKey 客户端生成的幂等键（UUID）
     * @param ttl     占位有效期（过期后同键可再次提交）
     * @return true = 首次请求（已占位，可继续执行业务）；false = 重复请求
     */
    public boolean tryAcquire(String scene, Long userId, String idemKey, Duration ttl) {
        Boolean ok = redisTemplate.opsForValue()
                .setIfAbsent(key(scene, userId, idemKey), "1", ttl);
        return Boolean.TRUE.equals(ok);
    }

    /**
     * 释放幂等键（业务执行失败时归还占位，允许客户端原键重试）。幂等。
     */
    public void release(String scene, Long userId, String idemKey) {
        redisTemplate.delete(key(scene, userId, idemKey));
    }

    /**
     * 记录首次请求的执行结果（供重复请求直接返回首次数据，避免客户端感知差异）。
     *
     * @param resultJson 首次结果的 JSON 串
     */
    public void storeResult(String scene, Long userId, String idemKey, String resultJson, Duration ttl) {
        redisTemplate.opsForValue().set(key(scene, userId, idemKey), resultJson, ttl);
    }

    /** 读取首次请求的结果；无占位或无结果返回 null。 */
    public String getResult(String scene, Long userId, String idemKey) {
        return redisTemplate.opsForValue().get(key(scene, userId, idemKey));
    }
}
