package com.manzhan.api.miniapp.security;

import com.manzhan.common.constant.RedisPrefix;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * C 端刷新令牌存储（Redis）：{@code c:refresh:{jti} = userId}，<b>一次性轮换</b>。
 *
 * <p>与 access 会话（{@link CSessionStore}，键以 userId 为锚）不同，refresh 以 jti 为锚：
 * 每个刷新令牌独立存在，刷新成功即删除旧键、签发新的 access + refresh ——
 * 「使用过即作废」，被盗用的旧 refresh token 无法重放。
 *
 * <p>到期由 Redis TTL 自动清理，无需后台任务。
 */
@Component
public class CRefreshTokenStore {

    private final StringRedisTemplate redisTemplate;

    public CRefreshTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    private String refreshKey(String jti) {
        return RedisPrefix.C_REFRESH + jti;
    }

    /** 签发 refresh token 后登记（TTL = refresh 有效期，30 天）。 */
    public void create(Long userId, String jti, Duration refreshTtl) {
        redisTemplate.opsForValue().set(refreshKey(jti), String.valueOf(userId), refreshTtl);
    }

    /**
     * 消费一个刷新令牌（<b>原子</b>：读取即删除，天然防并发重放）。
     *
     * <p><b>★ 为什么用 Lua 而非 {@code getAndDelete}（2026-10-06 修复）</b>：
     * {@code opsForValue().getAndDelete()} 底层是 Redis 6.2 才引入的 {@code GETDEL}，
     * 在 6.2 以下（本机实测 <b>5.0.14</b>）会直接报
     * {@code ERR unknown command 'GETDEL'}，
     * 表现为<b>刷新令牌接口 100% 报 500</b> —— 不是偶发，是全量不可用。
     *
     * <p>Lua 脚本同样由 Redis <b>单线程原子执行</b>，
     * 因此「读 + 删」的原子性与 {@code GETDEL} 完全等价，
     * 但兼容 Redis 2.6+ 的全部版本。
     *
     * @return 令牌存在且归属该用户返回 true（调用方随后签发新令牌对）；
     *         不存在 / 不归属返回 false（调用方按 40014 拒绝）
     */
    public boolean consume(Long userId, String jti) {
        Object value = redisTemplate.execute(GET_AND_DELETE_SCRIPT,
                List.of(refreshKey(jti)));
        return value != null && String.valueOf(value).equals(String.valueOf(userId));
    }

    /**
     * {@code GET} + {@code DEL} 的原子脚本。
     *
     * <p>返回被删掉的旧值；键不存在时返回 {@code nil}（Java 侧得到 {@code null}）。
     * 刻意<b>不</b>顺带比对 userId：比对放 Java 侧，便于日志区分
     * 「令牌不存在」与「令牌存在但归属他人」两种失败。
     */
    private static final RedisScript<String> GET_AND_DELETE_SCRIPT = RedisScript.of(
            "local v = redis.call('GET', KEYS[1]); "
                    + "if v then redis.call('DEL', KEYS[1]); end; "
                    + "return v;",
            String.class);

    /** 吊销一个刷新令牌（登出时与 access 会话一并清除）。幂等。 */
    public void remove(String jti) {
        redisTemplate.delete(refreshKey(jti));
    }
}
