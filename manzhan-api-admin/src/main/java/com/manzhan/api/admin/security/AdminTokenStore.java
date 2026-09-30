package com.manzhan.api.admin.security;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.core.ErrorCode;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.error.AdminErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 管理端令牌存储（Redis {@code admin:token:{adminId}}）。
 *
 * <p><b>为什么令牌要落 Redis</b>（契约 API-AUTH-02/03/05 的幂等与失效要求）：
 * 纯 JWT 是无状态的，签发后无法撤销。以下四种场景都要求「令牌立即失效」：
 * <ol>
 *   <li>重复登录 → 旧令牌失效（{@code 40015}「账号已被多人登录」）</li>
 *   <li>登出 → 令牌立即失效</li>
 *   <li>重置密码 / 停用账号 → 令牌立即失效（由管理端接口删除该 key 实现）</li>
 *   <li>会话超时（契约 2 小时）</li>
 * </ol>
 * 做法：Redis 里只存**当前有效的那一个令牌**，请求时比对 ——
 * 天然实现「后登录的顶掉先登录的」，无需维护多会话列表。
 *
 * <p>key 前缀 {@code admin:} 来自 {@link RedisPrefix}，与 C 端（{@code c:}）
 * 和双方共用（{@code biz:}）隔离，符合 ARCHITECTURE.md §7。
 */
@Component
public class AdminTokenStore {

    private final StringRedisTemplate redisTemplate;

    public AdminTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String key(Long adminId) {
        return RedisPrefix.ADMIN_TOKEN + adminId;
    }

    /** 登录成功后写入当前令牌，TTL 即会话超时。 */
    public void save(Long adminId, String token, Duration ttl) {
        redisTemplate.opsForValue().set(key(adminId), token, ttl);
    }

    /** 登出：删除令牌。幂等（key 不存在也返回成功，符合契约 API-AUTH-03）。 */
    public void remove(Long adminId) {
        redisTemplate.delete(key(adminId));
    }

    /**
     * 校验请求令牌是否为该账号当前有效的令牌。
     *
     * <p>不一致时抛 {@code 40015}（HTTP 400）—— 这既覆盖「被顶号」，
     * 也覆盖「登出/改密/停用后旧令牌仍在使用」。
     */
    public void assertCurrent(Long adminId, String token) {
        String current = redisTemplate.opsForValue().get(key(adminId));
        if (current == null || !current.equals(token)) {
            throw new BizException(AdminErrorCode.SESSION_INVALID);
        }
    }

    /**
     * 续期（无操作超时语义）。
     *
     * <p>契约的会话超时是「**无操作** 2 小时」，因此每次通过校验后刷新 TTL，
     * 而不是固定从登录时刻起算 2 小时。
     */
    public void touch(Long adminId, Duration ttl) {
        redisTemplate.expire(key(adminId), ttl);
    }

    /** 供 {@code @PreAuthorize} 之外的场景复用：判断错误码语义。 */
    public static ErrorCode sessionInvalid() {
        return AdminErrorCode.SESSION_INVALID;
    }
}
