package com.manzhan.domain.dict;

import com.manzhan.common.constant.RedisPrefix;
import jakarta.annotation.PostConstruct;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 字典快照缓存：本地内存 + RTopic 广播失效 + TTL 兜底（V3 字典实装，2026-10-13）。
 *
 * <h3>为什么缓存</h3>
 * <p>字典是<b>「写极少（运营动作）、读极频（每个页面渲染都要取标签文案）」</b>的典型配置表，
 * 且被<b>两个应用同时读</b>：管理端列表页每个状态标签、小程序每个 Tab 都要查一次。
 * 不缓存的话，231 条字典项会被反复从库里捞出来，而它的内容一天可能都不变一次。
 *
 * <h3>方案沿用 {@code SensitiveWordCacheSupport}（不是另发明一套）</h3>
 * <pre>
 *   读路径：entriesOf(code, loader) → 命中快照直接返回（纳秒级，零网络往返）
 *                                  → miss / 超 TTL → 调 loader 查库回填整份快照
 *   写路径：管理端 DictService 写库 → evict() 本地快照
 *                                 → publish() 广播 → 两端所有实例（含写端自身）evict
 * </pre>
 *
 * <h3>为什么是「整份快照」而不是「按 dictCode 分别缓存」</h3>
 * <p>64 组 / 231 项整体只有几十 KB，一次查完放一份 Map，比按组维护 N 个 key 更简单：
 * <ul>
 *   <li><b>失效只要一次</b>——运营改任意一项，{@code evict()} 即可，不必枚举受影响的 key；</li>
 *   <li><b>批量接口零成本</b>——{@code GET /api/dict?codes=a,b,c} 一次命中拿全，不是 N 次；</li>
 *   <li><b>没有部分失效的边界问题</b>——不会出现「A 组已刷新、B 组还是旧的」。</li>
 * </ul>
 * 代价是「改一项导致全量回填」，但在「一天改不到一次」的写入频率下，这个代价约等于零。
 *
 * <h3>快照只含<b>启用中</b>的项，两个消费方都不需要停用项</h3>
 * <p>快照收录 {@code status = ENABLED} 的行，两个读出口也只服务「渲染」：
 * 管理端的<b>字典维护页</b>走 {@code DictService#itemsOf} 直查全字段（含 id / version /
 * 停用项），<b>刻意不走本缓存</b>——它要真实 id 做乐观锁、要看到停用项才能重新启用。
 * 业务页面渲染与 C 端下发都只要「当前可用的选项」，停用项对它们本就没有意义。
 *
 * <p>因此两端 loader 的口径天然一致（都是 {@code ENABLED}），
 * 不存在「某一端缓存了停用项把另一端冲掉」的问题。
 *
 * <h3>为什么必须 TTL 兜底</h3>
 * <p>Redis pub/sub 是 fire-and-forget：实例重启窗口期 / 网络抖动时消息会丢。
 * TTL 保证最坏情况是「准实时生效」而非「永久不一致」，故广播发送失败只记日志、不阻断业务。
 *
 * <h3>跨应用</h3>
 * <p>api-admin（唯一写入方）与 api-c（读）是两个独立进程，共享同一 Redis 与同一份
 * {@code manzhan-domain}——本组件位于 {@code com.manzhan.domain.dict}，
 * <b>不在 C 端 {@code @ComponentScan} 排除的 {@code domain.admin..*} 之内</b>，
 * 故两端都会装配、两端都订阅，写端自身也能立即失效。
 * （Spring 的 {@code ApplicationEventPublisher} 仅单 JVM 内有效，故必须走 RTopic。）
 */
@Component
public class DictCacheSupport {

    private static final Logger log = LoggerFactory.getLogger(DictCacheSupport.class);

    /**
     * 本地快照兜底 TTL（毫秒）：广播消息丢失时的最终一致窗口。
     *
     * <p>取 60s 与 {@code SensitiveWordCacheSupport} 同口径——两者都是
     * 「运营偶发改一次的配置表」，60s 足以让「改完刷新页面就看到」成立，
     * 又不至于在写端崩溃时让两端长期读旧值。
     */
    private static final long FALLBACK_TTL_MILLIS = 60_000L;

    private final RedissonClient redissonClient;

    /** 全量快照：dictCode → 按 sort 升序的字典项。null = 未加载 / 已失效。 */
    private volatile Map<String, List<DictEntry>> snapshot;

    /** 快照加载时间戳，配合 TTL 判断是否过期兜底。 */
    private volatile long loadedAtMillis;

    public DictCacheSupport(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    /**
     * 取某个字典编码下的全部启用中字典项，未加载或超 TTL 时用 loader 查库回填。
     *
     * <p><b>返回的是快照里的不可变列表引用，调用方只读、不得修改</b>。
     *
     * @param dictCode 字典编码；null / 空白返回空列表
     * @param loader   回源函数，入参恒为 {@code null}（快照是全量的，按组查会退化成 N 次查库），
     *                 返回值应为<b>全表启用中</b>的字典项
     * @return 该编码下的字典项，按 sort 升序；无此编码时返回空列表（**不抛错**）
     */
    public List<DictEntry> entriesOf(String dictCode, Function<String, List<DictEntry>> loader) {
        if (dictCode == null || dictCode.isBlank()) {
            return List.of();
        }
        String code = dictCode.trim();
        Map<String, List<DictEntry>> current = snapshot;
        if (current == null || System.currentTimeMillis() - loadedAtMillis >= FALLBACK_TTL_MILLIS) {
            current = loadSnapshot(loader);
        }
        return current.getOrDefault(code, List.of());
    }

    /**
     * 广播失效并顺带清掉本实例的快照。
     *
     * <p>写端（管理端）在自己写库后调用。顺序是「先 evict 自己、再 publish 通知别人」，
     * 因为发布者自身也订阅了同一频道，evict 一次比等自己收到广播更快更确定。
     */
    public void evictAndPublish(String reason) {
        evict();
        try {
            redissonClient.getTopic(RedisPrefix.BIZ_DICT_REFRESH_TOPIC).publish(reason == null ? "" : reason);
        } catch (RuntimeException e) {
            // 广播失败不阻断业务：TTL 会在 60s 内兜底收敛，语义退化为「准实时生效」
            log.warn("[dict] 字典缓存刷新广播发送失败，本次变更将在 {}ms 后随 TTL 自动收敛：{}",
                    FALLBACK_TTL_MILLIS, e.toString());
        }
    }

    /** 失效本地快照（收到广播 / 写库后调用）；下一次读取触发重新查库。 */
    public void evict() {
        snapshot = null;
        loadedAtMillis = 0L;
    }

    /**
     * 启动时订阅字典变更广播。api-admin 与 api-c 两端都会装配本组件，
     * 因此两端实例都注册监听——写端自身也能及时失效，不至于读到自己的旧值。
     */
    @PostConstruct
    public void subscribeRefresh() {
        redissonClient.getTopic(RedisPrefix.BIZ_DICT_REFRESH_TOPIC)
                .addListener(String.class, (channel, msg) -> {
                    evict();
                    log.info("[dict] 字典缓存已刷新（收到广播 {}）：{}", RedisPrefix.BIZ_DICT_REFRESH_TOPIC,
                            msg == null ? "" : msg);
                });
    }

    /**
     * 回源并重建全量快照（双检锁，避免并发回源把库打穿）。
     *
     * <p>这里<b>不加 synchronized</b>：字典快照重建最多几百条、最多几十毫秒，
     * 而 synchronized 会把并发的读请求串行化在锁上。多个 loader 并发跑一次
     * （缓存击穿）代价是「多查一次全表」，远小于「所有读请求排队」——
     * 这正是缓存击穿该有的取舍：宁可多回源一次，不要把读路径的并发度让给回源。
     */
    private Map<String, List<DictEntry>> loadSnapshot(Function<String, List<DictEntry>> loader) {
        Map<String, List<DictEntry>> current = snapshot;
        if (current != null && System.currentTimeMillis() - loadedAtMillis < FALLBACK_TTL_MILLIS) {
            return current;
        }
        List<DictEntry> all = loader.apply(null);
        current = DictSnapshot.groupByCode(all);
        snapshot = current;
        loadedAtMillis = System.currentTimeMillis();
        log.debug("[dict] 字典快照已重建：{} 组", current.size());
        return current;
    }
}