package com.manzhan.api.miniapp.security;

import com.manzhan.common.constant.RedisPrefix;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * C 端会话存储（Redis）：{@code c:session:{userId} = 当前 access 的 jti}。
 *
 * <p><b>与管理端多会话模型的差异</b>：C 端是移动端单用户场景，会话键不含 sid ——
 * 新登录直接覆盖旧会话（旧 access 立即失效），语义即「同一用户同一时刻一个有效会话」。
 * 吊销（登出 / 封禁 / 注销）删除该键即可让令牌即时失效，这正是纯 JWT 做不到的能力。
 *
 * <p>key 前缀 {@code c:} 来自 {@link RedisPrefix}，与管理端（{@code admin:}）和
 * 双方共用（{@code biz:}）隔离（ARCHITECTURE.md §7）。
 */
@Component
public class CSessionStore {

    private final StringRedisTemplate redisTemplate;

    public CSessionStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String sessionKey(Long userId) {
        return RedisPrefix.C_SESSION + userId;
    }

    /** 登录成功后创建会话：写入当前 access 的 jti，TTL = access 有效期。 */
    public void create(Long userId, String jti, Duration accessTtl) {
        redisTemplate.opsForValue().set(sessionKey(userId), jti, accessTtl);
    }

    /**
     * 校验请求令牌是否仍是当前会话（未被新登录顶掉 / 未被登出吊销）。
     *
     * @return 会话有效且 jti 匹配返回 true
     */
    public boolean isValid(Long userId, String jti) {
        String current = redisTemplate.opsForValue().get(sessionKey(userId));
        return jti != null && jti.equals(current);
    }

    /** 会话续期（滑动过期：每次请求通过校验后刷新 TTL）。 */
    public void touch(Long userId, Duration accessTtl) {
        redisTemplate.expire(sessionKey(userId), accessTtl);
    }

    /** 吊销会话（登出 / 封禁 / 注销）。幂等。 */
    public void remove(Long userId) {
        redisTemplate.delete(sessionKey(userId));
    }
}
