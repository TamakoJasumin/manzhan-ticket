package com.manzhan.api.admin.security;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.error.AdminErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;

/**
 * 管理端会话存储（Redis）：access 会话 + refresh 令牌 + 会话索引，支持**多会话并存**。
 *
 * <p><b>为什么令牌要落 Redis</b>：纯 JWT 是无状态的，签发后无法撤销。以下场景都要求
 * 「令牌立即失效」：
 * <ol>
 *   <li>登出 → 仅当前会话失效（多端共存下不能误伤其他端）；</li>
 *   <li>修改密码 / 管理端重置密码 / 停用账号 → 该账号**全部**会话失效；</li>
 *   <li>refresh token 轮换 → 旧刷新令牌一次性作废。</li>
 * </ol>
 *
 * <p><b>多会话模型</b>（契约改造点：放宽单点登录）：每次登录生成一个随机
 * {@code sid}（会话 id）， access 会话与 refresh 令牌分别落在
 * {@code admin:token:{adminId}:{sid}} 与 {@code admin:refresh:{adminId}:{sid}}，
 * 互不干扰 —— 普通的新登录**不再顶掉**旧会话；只有显式登出（删单个会话）或
 * 改密 / 停用（{@link #revokeAll} 删全部）才让令牌失效。
 * 一个账号下的 {@code sid} 全量记录在 {@code admin:token:idx:{adminId}}（Set），
 * 批量吊销时遍历该索引，避免使用 SCAN / KEYS。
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

    private String accessKey(Long adminId, String sid) {
        return RedisPrefix.ADMIN_TOKEN + adminId + ":" + sid;
    }

    private String refreshKey(Long adminId, String sid) {
        return RedisPrefix.ADMIN_REFRESH + adminId + ":" + sid;
    }

    private String idxKey(Long adminId) {
        return RedisPrefix.ADMIN_SESSION_IDX + adminId;
    }

    /**
     * 登录成功后创建会话：access 会话（滑动 TTL）+ refresh 令牌（固定 TTL），
     * 并登记进会话索引。
     */
    public void createSession(Long adminId, String sid, Duration accessTtl, Duration refreshTtl) {
        redisTemplate.opsForValue().set(accessKey(adminId, sid), "1", accessTtl);
        redisTemplate.opsForValue().set(refreshKey(adminId, sid), "1", refreshTtl);
        redisTemplate.opsForSet().add(idxKey(adminId), sid);
        redisTemplate.expire(idxKey(adminId), refreshTtl);
    }

    /**
     * 校验请求令牌所属会话是否仍然有效（未被登出 / 改密吊销）。
     *
     * <p>失效时抛 {@code 40015} —— 多会话改造后该错误码仅表示
     * 「显式登出 / 改密 / 停用后旧令牌仍在使用」，不再因「又登录了一次」触发。
     */
    public void assertAccess(Long adminId, String sid) {
        Boolean exists = redisTemplate.hasKey(accessKey(adminId, sid));
        if (!Boolean.TRUE.equals(exists)) {
            throw new BizException(AdminErrorCode.SESSION_INVALID);
        }
    }

    /**
     * access 会话续期（无操作超时语义）。
     *
     * <p>契约的会话超时是「**无操作** 2 小时」，因此每次通过校验后刷新 TTL，
     * 而不是固定从登录时刻起算。
     */
    public void touchAccess(Long adminId, String sid, Duration ttl) {
        redisTemplate.expire(accessKey(adminId, sid), ttl);
    }

    /** refresh 令牌是否仍然有效（存在即有效，TTL 到期自动清理）。 */
    public boolean hasRefresh(Long adminId, String sid) {
        Boolean exists = redisTemplate.hasKey(refreshKey(adminId, sid));
        return Boolean.TRUE.equals(exists);
    }

    /** 吊销单个会话：access + refresh 一并删除（登出 / refresh 轮换）。幂等。 */
    public void removeSession(Long adminId, String sid) {
        redisTemplate.delete(accessKey(adminId, sid));
        redisTemplate.delete(refreshKey(adminId, sid));
        redisTemplate.opsForSet().remove(idxKey(adminId), sid);
    }

    /**
     * 吊销该账号的全部会话（改密 / 管理端重置密码 / 停用账号）。
     * 旧 token 下次请求将收到 {@code 40015}。
     */
    public void revokeAll(Long adminId) {
        String idx = idxKey(adminId);
        Set<String> sids = redisTemplate.opsForSet().members(idx);
        if (sids != null) {
            for (String sid : sids) {
                redisTemplate.delete(accessKey(adminId, sid));
                redisTemplate.delete(refreshKey(adminId, sid));
            }
        }
        redisTemplate.delete(idx);
    }
}
