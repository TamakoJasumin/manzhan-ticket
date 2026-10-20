package com.manzhan.common.constant;

/**
 * Redis key 前缀规范（见 docs/ARCHITECTURE.md §7）。
 *
 * <p>两个应用共用同一个 Redis 实例，key 必须带前缀，避免误删他方缓存：
 * <ul>
 *   <li>{@code c:} —— 仅 C 端读写</li>
 *   <li>{@code admin:} —— 仅管理端读写</li>
 *   <li>{@code biz:} —— 双方共用（同一份业务数据），只允许通过 manzhan-domain 内的工具类读写，<b>禁止在 Controller 里裸写</b></li>
 *   <li>{@code biz:lock:} —— 分布式锁专用前缀（统一用 Redisson）</li>
 * </ul>
 */
public final class RedisPrefix {

    /** 仅 C 端 */
    public static final String C = "c:";

    /** 仅管理端 */
    public static final String ADMIN = "admin:";

    /** 双方共用 */
    public static final String BIZ = "biz:";

    /** 分布式锁（所有锁 key 一律以此开头） */
    public static final String BIZ_LOCK = "biz:lock:";

    // ==================== 管理端常用 key ====================

    /** 管理端令牌：admin:token:{adminId}:{sid}（多会话并存，sid 为会话 id） */
    public static final String ADMIN_TOKEN = ADMIN + "token:";

    /** 管理端会话索引：admin:token:idx:{adminId}（Set，member=sid，用于批量吊销） */
    public static final String ADMIN_SESSION_IDX = ADMIN_TOKEN + "idx:";

    /** 管理端刷新令牌：admin:refresh:{adminId}:{sid} */
    public static final String ADMIN_REFRESH = ADMIN + "refresh:";

    /**
     * 管理端会话元数据：admin:session:meta:{adminId}:{sid}（Hash）
     *
     * <p>字段 {@code deviceId / deviceName / ip / loginAt / lastSeenAt}，TTL 与 refresh 令牌同寿。
     * 与 {@code admin:token:*}（只存 "1" 标记）分开存放：会话是否有效必须是一次
     * {@code EXISTS} 就能判定的极轻量检查，不能因为要带设备信息而变成读整个 Hash。
     */
    public static final String ADMIN_SESSION_META = ADMIN + "session:meta:";

    /** 管理端刷新频控：admin:refresh:limit:{ip}（固定窗口计数） */
    public static final String ADMIN_REFRESH_LIMIT = ADMIN_REFRESH + "limit:";

    /** 图形验证码：admin:captcha:{uuid} */
    public static final String ADMIN_CAPTCHA = ADMIN + "captcha:";

    /** 登录失败计数：admin:login:fail:{account} */
    public static final String ADMIN_LOGIN_FAIL = ADMIN + "login:fail:";

    // ==================== C 端常用 key（仅 manzhan-api-c 读写） ====================

    /** C 端会话：c:session:{userId} = 当前 access 会话 jti（新登录顶掉旧会话，滑动 TTL） */
    public static final String C_SESSION = C + "session:";

    /** C 端刷新令牌：c:refresh:{jti} = userId（一次性轮换，消费即删） */
    public static final String C_REFRESH = C + "refresh:";

    /** C 端幂等键：c:idem:{scene}:{userId}:{key}（scene ∈ order / msg / signup …） */
    public static final String C_IDEM = C + "idem:";

    /** C 端限流：c:limit:{scene}:{dim}（固定窗口计数） */
    public static final String C_LIMIT = C + "limit:";

    /** C 端缓存根前缀 */
    public static final String C_CACHE = C + "cache:";

    /** C 端订单状态统计缓存：c:cache:order:summary:{userId} */
    public static final String C_CACHE_ORDER_SUMMARY = C_CACHE + "order:summary:";

    /** C 端票券状态统计缓存：c:cache:ticket:summary:{userId} */
    public static final String C_CACHE_TICKET_SUMMARY = C_CACHE + "ticket:summary:";

    /** C 端预支付单缓存：c:pay:prepay:{orderId}（prepay_id 短期复用） */
    public static final String C_PAY_PREPAY = C + "pay:prepay:";

    // ==================== 业务共用 key ====================

    /** 票种库存：biz:stock:ticket_type:{id} */
    public static final String BIZ_STOCK_TICKET_TYPE = BIZ + "stock:ticket_type:";

    /** 存储签名令牌：biz:storage:sign:{key}（本地存储的短期「签名 URL」令牌） */
    public static final String BIZ_STORAGE_SIGN = BIZ + "storage:sign:";

    /** 敏感词缓存刷新广播：biz:sensitive:refresh:topic（Redisson RTopic 频道名，非普通 key，
     *  读写统一收敛在 manzhan-domain 的 SensitiveWordCacheSupport） */
    public static final String BIZ_SENSITIVE_REFRESH_TOPIC = BIZ + "sensitive:refresh:topic";

    /** 字典缓存刷新广播：biz:dict:refresh:topic（Redisson RTopic 频道名，非普通 key，
     *  读写统一收敛在 manzhan-domain 的 DictCacheSupport）。
     *
     *  <p>管理端是字典的唯一写入方，C 端是纯读方，两者是两个独立进程 ——
     *  Spring 的 ApplicationEventPublisher 只在单 JVM 内有效，必须走 RTopic 才能跨应用失效。
     *  快照本身放<b>各实例的本地内存</b>（231 条约几十 KB，够小到不值得走网络），
     *  故本频道承载的是「失效通知」而非数据。 */
    public static final String BIZ_DICT_REFRESH_TOPIC = BIZ + "dict:refresh:topic";

    private RedisPrefix() {
    }

    public static String c(String suffix) {
        return C + suffix;
    }

    public static String admin(String suffix) {
        return ADMIN + suffix;
    }

    public static String biz(String suffix) {
        return BIZ + suffix;
    }

    /** 业务锁：biz:lock:{name} */
    public static String lock(String name) {
        return BIZ_LOCK + name;
    }

    /** 定时任务锁：biz:lock:job:{jobName}（见 ARCHITECTURE.md §8） */
    public static String jobLock(String jobName) {
        return BIZ_LOCK + "job:" + jobName;
    }
}
