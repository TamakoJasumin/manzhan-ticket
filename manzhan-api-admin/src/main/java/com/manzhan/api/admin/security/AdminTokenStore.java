package com.manzhan.api.admin.security;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.domain.admin.error.AdminErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 管理端会话存储（Redis）：access 会话 + refresh 令牌 + 会话索引 + 会话元数据，支持**多会话并存**。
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
 * <p><b>★ 会话元数据（2026-10-20 安卓值班台 P0 新增）</b>：
 * 原实现每个 sid 只存一个 {@code "1"} 标记，无法回答「这是哪台设备、什么时候登录的」——
 * 而「我的 · 设备会话」页与「远程下线」都依赖这两个问题。
 * 故新增 {@code admin:session:meta:{adminId}:{sid}}（Hash：{@code deviceId / deviceName /
 * ip / loginAt / lastSeenAt}），TTL 与 refresh 令牌同寿。
 * <ul>
 *   <li><b>与会话标记分开存</b>：{@code assertAccess} 每个请求都要跑，必须保持
 *       一次 {@code EXISTS} 的极轻量检查，不能顺带读整个 Hash；</li>
 *   <li><b>refresh 必须迁移 meta</b>：{@code AdminLoginService#refresh} 每次轮换 sid
 *       （新增 sid、删旧 sid），不迁移就等于「续期一次设备列表就清空」；</li>
 *   <li><b>sid 是可信来源</b>：{@code deviceId} 由客户端生成并持久化、经
 *       {@code X-Device-Id} 头上报，服务端<b>不</b>从 UA 猜 —— UA 可任意伪造，
 *       而「踢设备」这类操作的定位依据必须来自客户端自己声明的稳定标识。</li>
 * </ul>
 *
 * <p>key 前缀 {@code admin:} 来自 {@link RedisPrefix}，与 C 端（{@code c:}）
 * 和双方共用（{@code biz:}）隔离，符合 ARCHITECTURE.md §7。
 */
@Component
public class AdminTokenStore {

    /** 会话元数据字段名（与前端「设备会话」列表一一对应） */
    private static final String F_DEVICE_ID = "deviceId";
    private static final String F_DEVICE_NAME = "deviceName";
    private static final String F_IP = "ip";
    private static final String F_LOGIN_AT = "loginAt";
    private static final String F_LAST_SEEN_AT = "lastSeenAt";

    /** 元数据里的时间一律按此格式落 Redis，读出来也按此解析（与契约时间格式一致） */
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final StringRedisTemplate redisTemplate;

    public AdminTokenStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 会话元数据（登录时写入，refresh 时迁移到新 sid）。
     *
     * <p>{@code loginAt} 是「这一串会话第一次登录的时间」——refresh 轮换时<b>不</b>重置，
     * 否则「登录于 09:12」会在每次静默续期后变成「刚刚」，设备列表失去排查价值。
     *
     * @param deviceId   客户端生成的持久设备标识（可能为空：Web 端不强制上报）
     * @param deviceName 设备展示名（如 {@code Xiaomi 14 · Android 15}）
     * @param ip         登录 IP
     * @param loginAt    登录时间
     * @param lastSeenAt 最近一次请求时间
     */
    public record SessionMeta(String deviceId, String deviceName, String ip,
                              LocalDateTime loginAt, LocalDateTime lastSeenAt) {

        /** 供「设备会话」列表直接展示的时间文本 */
        public String loginAtText() {
            return loginAt == null ? null : loginAt.format(TIME_FORMAT);
        }

        /** 供「设备会话」列表直接展示的时间文本 */
        public String lastSeenAtText() {
            return lastSeenAt == null ? null : lastSeenAt.format(TIME_FORMAT);
        }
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

    private String metaKey(Long adminId, String sid) {
        return RedisPrefix.ADMIN_SESSION_META + adminId + ":" + sid;
    }

    /**
     * 登录成功后创建会话：access 会话（滑动 TTL）+ refresh 令牌（固定 TTL），
     * 并登记进会话索引 + 写入会话元数据。
     *
     * @param meta 设备 / 时间信息；为 {@code null} 时不写（仅用于无设备语义的内部调用）
     */
    public void createSession(Long adminId, String sid, Duration accessTtl, Duration refreshTtl,
                              SessionMeta meta) {
        redisTemplate.opsForValue().set(accessKey(adminId, sid), "1", accessTtl);
        redisTemplate.opsForValue().set(refreshKey(adminId, sid), "1", refreshTtl);
        redisTemplate.opsForSet().add(idxKey(adminId), sid);
        redisTemplate.expire(idxKey(adminId), refreshTtl);
        if (meta != null) {
            writeMeta(adminId, sid, meta, refreshTtl);
        }
    }

    /** 覆盖写会话元数据（TTL 与 refresh 令牌对齐：refresh 没了，设备列表就不该再显示它）。 */
    private void writeMeta(Long adminId, String sid, SessionMeta meta, Duration ttl) {
        Map<String, String> map = new HashMap<>();
        map.put(F_DEVICE_ID, nullToEmpty(meta.deviceId()));
        map.put(F_DEVICE_NAME, nullToEmpty(meta.deviceName()));
        map.put(F_IP, nullToEmpty(meta.ip()));
        map.put(F_LOGIN_AT, meta.loginAt() == null ? "" : meta.loginAt().format(TIME_FORMAT));
        map.put(F_LAST_SEEN_AT,
                meta.lastSeenAt() == null ? "" : meta.lastSeenAt().format(TIME_FORMAT));
        String key = metaKey(adminId, sid);
        redisTemplate.opsForHash().putAll(key, map);
        redisTemplate.expire(key, ttl);
    }

    /**
     * 读会话元数据；不存在（旧会话 / 已过期 / Redis 里没有）返回 {@code null}。
     *
     * <p>调用方必须容忍 {@code null}：本改造上线前登录的会话只有标记没有 meta，
     * 它们照样有效，只是设备列表里显示为「未知设备」。
     */
    public SessionMeta readMeta(Long adminId, String sid) {
        Map<Object, Object> raw = redisTemplate.opsForHash().entries(metaKey(adminId, sid));
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        return new SessionMeta(
                str(raw.get(F_DEVICE_ID)),
                str(raw.get(F_DEVICE_NAME)),
                str(raw.get(F_IP)),
                parseTime(str(raw.get(F_LOGIN_AT))),
                parseTime(str(raw.get(F_LAST_SEEN_AT))));
    }

    /**
     * refresh 轮换时把元数据从旧 sid 迁到新 sid（{@code loginAt} 保持原值）。
     *
     * <p>必须在 {@link #removeSession} 旧 sid <b>之前</b>调用 —— 旧 key 删了就没得迁移。
     * 旧会话没有 meta 时兜底写一条「最小可用」的（至少 lastSeenAt 是真实的）。
     */
    public void migrateMeta(Long adminId, String oldSid, String newSid, Duration refreshTtl) {
        SessionMeta old = readMeta(adminId, oldSid);
        LocalDateTime now = LocalDateTime.now(ZONE);
        SessionMeta next = old == null
                ? new SessionMeta(null, null, null, now, now)
                : new SessionMeta(old.deviceId(), old.deviceName(), old.ip(),
                        old.loginAt() == null ? now : old.loginAt(), now);
        writeMeta(adminId, newSid, next, refreshTtl);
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

    /** 该 sid 的 access 会话是否仍然存在（设备列表过滤失效会话用）。 */
    public boolean isAlive(Long adminId, String sid) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(accessKey(adminId, sid)));
    }

    /**
     * access 会话续期（无操作超时语义）+ 顺带刷新 {@code lastSeenAt}。
     *
     * <p>契约的会话超时是「**无操作** 2 小时」，因此每次通过校验后刷新 TTL，
     * 而不是固定从登录时刻起算。
     *
     * <p><b>lastSeenAt 为什么要在这里刷</b>：这是唯一「每个请求都会经过」的地方，
     * 在控制器里刷会漏掉大量只走过滤链的请求，设备列表就会显示出一个不随时间变化的
     * 假「最近活跃」时间。
     * <p><b>代价与边界</b>：每个已认证请求多一次 {@code HSET}（不额外读 Redis：
     * 用 {@code EXPIRE} 的返回值判定会话是否还在）。极端情况下（meta 已过期而
     * access 仍在）会重建一条只有 {@code lastSeenAt} 的 meta，
     * 表现为设备列表里该行「登录时间 —」，比让整个请求失败合理。
     */
    public void touchAccess(Long adminId, String sid, Duration ttl) {
        Boolean alive = redisTemplate.expire(accessKey(adminId, sid), ttl);
        if (Boolean.TRUE.equals(alive)) {
            redisTemplate.opsForHash().put(metaKey(adminId, sid), F_LAST_SEEN_AT,
                    LocalDateTime.now(ZONE).format(TIME_FORMAT));
        }
    }

    /** refresh 令牌是否仍然有效（存在即有效，TTL 到期自动清理）。 */
    public boolean hasRefresh(Long adminId, String sid) {
        Boolean exists = redisTemplate.hasKey(refreshKey(adminId, sid));
        return Boolean.TRUE.equals(exists);
    }

    /** 吊销单个会话：access + refresh + meta 一并删除（登出 / refresh 轮换 / 远程踢出）。幂等。 */
    public void removeSession(Long adminId, String sid) {
        redisTemplate.delete(accessKey(adminId, sid));
        redisTemplate.delete(refreshKey(adminId, sid));
        redisTemplate.delete(metaKey(adminId, sid));
        redisTemplate.opsForSet().remove(idxKey(adminId), sid);
    }

    /**
     * 该账号所有<b>仍然有效</b>的 sid（索引里可能有已过期未清理的成员，按 access key 过滤）。
     *
     * <p>索引 Set 自身有 TTL，但它是「最后一次登录 / 续期」起算的滑动窗口，
     * 与每个 sid 各自的过期时间不同步 —— 索引里挂着已死 sid 是常态，必须过滤。
     */
    public List<String> aliveSessions(Long adminId) {
        Set<String> sids = redisTemplate.opsForSet().members(idxKey(adminId));
        if (sids == null || sids.isEmpty()) {
            return List.of();
        }
        // LinkedHashSet 保持稳定顺序（Set 的迭代顺序不定，设备列表会跳动）
        return new ArrayList<>(new LinkedHashSet<>(sids)).stream()
                .filter(sid -> sid != null && isAlive(adminId, sid))
                .toList();
    }

    /**
     * 吊销该账号除指定 sid 外的全部会话（「退出其他所有设备」）。
     *
     * @return 实际吊销的数量（幂等：当前 sid 不在索引里时返回 0）
     */
    public int revokeOthers(Long adminId, String keepSid) {
        int revoked = 0;
        for (String sid : aliveSessions(adminId)) {
            if (sid.equals(keepSid)) {
                continue;
            }
            removeSession(adminId, sid);
            revoked++;
        }
        return revoked;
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
                redisTemplate.delete(metaKey(adminId, sid));
            }
        }
        redisTemplate.delete(idx);
    }

    // ==================== 内部工具 ====================

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Redis Hash 取出的值统一成字符串（{@code ""} 视为 {@code null}，与写入侧对应）。 */
    private static String str(Object value) {
        if (value == null) {
            return null;
        }
        String s = value.toString();
        return s.isEmpty() ? null : s;
    }

    private static LocalDateTime parseTime(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalDateTime.parse(text, TIME_FORMAT);
        } catch (RuntimeException ex) {
            // 脏数据不应让「设备会话」整页 500，退化为展示空时间
            return null;
        }
    }
}
