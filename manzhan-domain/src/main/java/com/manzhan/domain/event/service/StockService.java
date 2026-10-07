package com.manzhan.domain.event.service;

import com.manzhan.common.constant.RedisPrefix;
import com.manzhan.common.error.BizException;
import com.manzhan.common.error.CommonErrorCode;
import com.manzhan.domain.event.entity.StockAdjustLog;
import com.manzhan.domain.event.entity.TicketType;
import com.manzhan.domain.event.mapper.StockAdjustLogMapper;
import com.manzhan.domain.event.mapper.TicketTypeMapper;
import com.manzhan.domain.event.model.StockReconcileResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * <b>库存内核</b>（ARCHITECTURE.md §5.2 / ARCHITECTURE-C-EXPANSION §A.3 新增项）。
 *
 * <p><b>唯一写入口纪律</b>：{@code ticket_type} 的 {@code total_stock / sold_stock /
 * locked_stock / available_stock} <b>只能</b>由本类修改。任何其他 service
 * （含管理端 {@code TicketTypeService#stockAdjust} 的 {@code total_stock} 调整）
 * 都不得直接 {@code UPDATE} 这三列 —— 这是超卖率必须为 0 的结构性前提，
 * 不是编码偏好。
 *
 * <h3>两阶段库存模型</h3>
 * <pre>
 *   下单：Redis 预扣（reserve，Lua 原子读-判-扣） → DB 锁库（lockDb，条件更新）
 *   超时/取消：release（DB 解锁 + Redis 归还）
 *   支付成功：sell（DB locked → sold，Redis 不动）
 *   退款：<b>不回滚库存</b>（refund.rollback_stock=false，§10.1 第 12 项），
 *         限购额度释放由票券转 VOIDED（dedup_key 置 NULL）自动完成，与本类无关
 *   定时：reconcile（以 DB 为准重建 Redis 缓存）
 * </pre>
 *
 * <h3>为什么需要 Redis 层</h3>
 * DB 条件更新（{@code WHERE available_stock >= n}）本身已经能防超卖，
 * 但它靠<b>行锁 + 版本冲突</b>实现，高并发抢票时大量请求会失败在数据库上。
 * Redis 预扣把绝大多数「本来就会失败」的请求在内存里就挡掉，
 * DB 只承接真正成功的下单 —— 这是「读-判-扣」必须<b>原子</b>的原因：
 * 非原子的 GET-then-SET 在两个并发请求下会同时读到同一余量、双双通过判定，造成预扣超额。
 *
 * <h3>失败回滚（BR-BUY-012 / D.2 时序图）</h3>
 * <ul>
 *   <li>预扣阶段某票种失败 → 释放<b>本单已预扣项</b>（部分成功不整单保留），抛 40303；</li>
 *   <li>DB 锁库影响行数 = 0（并发失败）→ <b>回滚全部 Redis 预扣</b>，抛 40302。</li>
 * </ul>
 * 两个方向的回滚都必须做，缺一个就会出现「Redis 永久少卖」或「Redis 超卖」，
 * 前者表现为后续用户永远买不到票，后者表现为超卖。
 *
 * <p><b>流水</b>：每次 DB 侧库存变更都写 {@code stock_adjust_log}（BR-STK-006/007），
 * {@code source} 取 {@code ORDER / PAY / CANCEL / SYSTEM}，与供给侧
 * {@code TicketTypeService#stockAdjust} 的 {@code MANUAL} 语义并列。
 */
@Service
public class StockService {

    private static final Logger log = LoggerFactory.getLogger(StockService.class);

    /**
     * 预扣 Lua 脚本：<b>读-判-扣三步整体原子</b>。
     *
     * <p>语义：
     * <ul>
     *   <li>KEYS[1] = {@code biz:stock:ticket_type:{id}}，值为当前 Redis 可售余量；</li>
     *   <li>ARGV[1] = 预扣数量 n；</li>
     *   <li>返回值 {@code 1} = 预扣成功（已 DECRBY）；{@code 0} = 余量不足（未改动）；
     *       {@code -1} = key 不存在（需先由 {@link #ensureCache} 初始化）。</li>
     * </ul>
     *
     * <p><b>为什么必须整体原子</b>：Redis 单条命令原子，但 GET/DECRBY 是两条命令，
     * 中间存在可观测的间隙；两个并发请求可能都读到余量 1、都判定通过、都去扣，
     * 造成 Redis 侧净扣 2（超卖）。Lua 把三步放进一个脚本执行，Redis 单线程执行脚本期间
     * 不会处理其他命令，从而消除间隙。
     *
     * <p><b>为什么不用 SETNX 之类「先占位再回填」的两段式</b>：两段式需要在回填失败时补偿，
     * 而补偿本身又可能失败（进程崩溃），最终仍要靠对账兜底；Lua 单脚本失败即无副作用，
     * 语义更干净。
     */
    private static final String RESERVE_LUA = """
            local cur = redis.call('GET', KEYS[1])
            if cur == false then
              return -1
            end
            local available = tonumber(cur)
            local need = tonumber(ARGV[1])
            if available == nil or need <= 0 then
              return -1
            end
            if available < need then
              return 0
            end
            redis.call('DECRBY', KEYS[1], need)
            return 1
            """;

    /** 归还 Lua 脚本：INCRBY 后返回归还后的余量（同样用脚本避免与 reconcile 交错）。 */
    private static final String RELEASE_LUA = """
            if redis.call('EXISTS', KEYS[1]) == 0 then
              return -1
            end
            return redis.call('INCRBY', KEYS[1], ARGV[1])
            """;

    /**
     * Redis 库存键的 TTL（小时）。
     *
     * <p>设 TTL 而非永久，是为了兜住「DB 被直接改库存 / Redis 数据丢失」这类外部漂移：
     * 键过期后下一次访问会由 {@link #ensureCache} 以 DB 为准重建。
     * 2 小时覆盖了「下单 → 支付」的全窗口，正常流程中不会中途过期。
     */
    private static final int STOCK_KEY_TTL_HOURS = 2;

    /** 对账时 Redis 余量与 DB 余量的容差（张）：0 表示必须严格相等 */
    private static final int RECONCILE_TOLERANCE = 0;

    private static final DefaultRedisScript<Long> RESERVE_SCRIPT =
            new DefaultRedisScript<>(RESERVE_LUA, Long.class);

    private static final DefaultRedisScript<Long> RELEASE_SCRIPT =
            new DefaultRedisScript<>(RELEASE_LUA, Long.class);

    private final TicketTypeMapper ticketTypeMapper;
    private final StockAdjustLogMapper stockAdjustLogMapper;
    private final StringRedisTemplate redisTemplate;

    public StockService(TicketTypeMapper ticketTypeMapper,
                        StockAdjustLogMapper stockAdjustLogMapper,
                        StringRedisTemplate redisTemplate) {
        this.ticketTypeMapper = ticketTypeMapper;
        this.stockAdjustLogMapper = stockAdjustLogMapper;
        this.redisTemplate = redisTemplate;
    }

    // ==================== 对外四个方法 ====================

    /**
     * 第一阶段：Redis 原子预扣（BR-STK-001）。
     *
     * <p><b>不写库、不加行锁</b>，只改 Redis 可售余量；失败返回 {@code false} 由调用方决定
     * 是「整单失败」还是「剔除该项」（BR-BUY-012 部分成功不整单回滚）。
     *
     * <p>Redis 键不存在时（首次访问 / TTL 过期）会<b>以 DB available_stock 为准初始化</b>再重试一次，
     * 避免冷启动时全量下单被判为库存不足。
     *
     * @param ticketTypeId 票种 ticket_type.id
     * @param qty          预扣数量（必须 > 0）
     * @return true = 预扣成功；false = 余量不足
     * @throws BizException 票种不存在 / qty 非法
     */
    public boolean reserve(Long ticketTypeId, int qty) {
        TicketType ticketType = requireTicketType(ticketTypeId);
        if (qty <= 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "预扣数量必须大于 0");
        }
        String key = stockKey(ticketTypeId);
        ensureCache(ticketTypeId, ticketType.getAvailableStock());
        Long result = redisTemplate.execute(RESERVE_SCRIPT, List.of(key), String.valueOf(qty));
        long code = result == null ? -1L : result;
        if (code == -1L) {
            // 竞态：ensureCache 之后键又被清（如刚好过期）。重试一次，仍失败则按不足处理。
            ensureCache(ticketTypeId, reloadAvailableStock(ticketTypeId));
            Long retry = redisTemplate.execute(RESERVE_SCRIPT, List.of(key), String.valueOf(qty));
            code = retry == null ? -1L : retry;
        }
        if (code == 1L) {
            return true;
        }
        log.info("Redis 预扣失败：ticketTypeId={}, qty={}, redisAvailable={}", ticketTypeId, qty,
                readCache(ticketTypeId));
        return false;
    }

    /**
     * 第二阶段：DB 锁库（条件更新，<b>必须以影响行数判定成败</b>）。
     *
     * <p>SQL 形态：
     * <pre>
     * UPDATE ticket_type
     *    SET locked_stock = locked_stock + n,
     *        available_stock = available_stock - n
     *  WHERE id = ? AND available_stock >= n
     * </pre>
     * 条件更新让「判定」与「扣减」在同一条 SQL 内由数据库保证原子，
     * 因此<b>无需</b>先查后写（先查后写在并发下必然超卖）。
     *
     * <p><b>影响行数为 0 的两种成因</b>（对调用方处置相同，均需回滚 Redis 预扣）：
     * DB 余量已被并发订单抢完；票种已被逻辑删除。
     *
     * @param ticketTypeId 票种 id
     * @param qty          锁定数量
     * @return true = 锁库成功（并已写流水）；false = 影响行数 0（并发失败，调用方<b>必须</b>回滚 Redis）
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public boolean lockDb(Long ticketTypeId, int qty) {
        if (qty <= 0) {
            throw new BizException(CommonErrorCode.PARAM_ERROR, "锁定数量必须大于 0");
        }
        TicketType before = requireTicketType(ticketTypeId);

        // 条件更新：判定与扣减在同一条 SQL 内原子完成（不使用乐观锁 version ——
        // version 冲突是「整行重试」语义，而此处需要的是「余量不足即失败」的判定语义）
        int affected = ticketTypeMapper.lockStock(ticketTypeId, qty);
        if (affected == 0) {
            return false;
        }

        TicketType after = requireTicketType(ticketTypeId);
        writeLog(before, after, StockAdjustLog.TYPE_LOCK, StockAdjustLog.SOURCE_ORDER,
                "下单锁库存", null, null);
        return true;
    }

    /**
     * 释放库存（超时关单 / 用户取消 / 下单回滚）。
     *
     * <p><b>两个方向都要还</b>：
     * <ol>
     *   <li>DB：{@code locked_stock -= n; available_stock += n}
     *       （同样用条件更新 {@code WHERE locked_stock >= n}，防重复释放把锁定量扣成负数）；</li>
     *   <li>Redis：{@code INCRBY n} 归还预扣，使其他用户可以买到。</li>
     * </ol>
     *
     * <p><b>幂等性</b>：DB 侧条件更新使重复调用安全（第二次 affected=0，直接返回）；
     * Redis 侧的重复归还由调用方保证只调一次（{@code OrderQueryService#cancel} 与
     * 超时关单任务都先做状态流转判定，只有成功流转的那一方会走到这里）。
     *
     * @param orderId 关联订单（写流水用，可为 null）
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void release(Long ticketTypeId, int qty, Long orderId, String reason) {
        if (qty <= 0) {
            return;
        }
        TicketType before = requireTicketType(ticketTypeId);

        int affected = ticketTypeMapper.unlockStock(ticketTypeId, qty);
        if (affected == 0) {
            // 未锁定过（已释放或从未锁定）：DB 无需改动，但 Redis 仍需兜底归还，
            // 否则会出现「DB 已释放、Redis 永久少卖」
            addBackToRedis(ticketTypeId, qty);
            log.warn("释放库存时 DB 未命中锁定量（可能已释放），ticketTypeId={}, qty={}", ticketTypeId, qty);
            return;
        }

        TicketType after = requireTicketType(ticketTypeId);
        writeLog(before, after, StockAdjustLog.TYPE_UNLOCK,
                orderId == null ? StockAdjustLog.SOURCE_SYSTEM : StockAdjustLog.SOURCE_CANCEL,
                reason == null ? "释放锁定库存" : reason, orderId, null);
        addBackToRedis(ticketTypeId, qty);
    }

    /**
     * 支付成功：锁定转已售（{@code locked_stock -= n; sold_stock += n}）。
     *
     * <p><b>不动 available_stock</b>：可售余量在锁库阶段已扣过，此处只换归属列。
     * <b>也不动 Redis</b>：预扣的余量早已扣减，售出是它的最终归宿。
     *
     * @param orderId 关联订单（写流水用）
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void sell(Long ticketTypeId, int qty, Long orderId) {
        if (qty <= 0) {
            return;
        }
        TicketType before = requireTicketType(ticketTypeId);
        int affected = ticketTypeMapper.sellStock(ticketTypeId, qty);
        if (affected == 0) {
            // 锁定量不足属数据不一致（不应发生）：抛错让支付回调返回 FAIL 触发微信重推，
            // 而不是静默少记销量 —— 后者会让财务对账出现无法解释的差额
            throw new BizException(CommonErrorCode.SYSTEM_ERROR, "库存锁定量异常，请重试");
        }
        TicketType after = requireTicketType(ticketTypeId);
        writeLog(before, after, StockAdjustLog.TYPE_SELL, StockAdjustLog.SOURCE_PAY,
                "支付成功出票", orderId, null);
    }

    /**
     * 库存对账：以 DB 为准重建 Redis 缓存，并回报差异。
     *
     * <p>由定时任务 {@code stock-reconcile} 周期调用（T05 落地 {@code @Scheduled} + {@code biz:lock:job:*}）。
     * 单票种口径：{@code available = total - sold - locked}，与 DB 列值一并比对。
     *
     * @return 差异详情；一致时 {@code consistent = true} 且 {@code diff = 0}
     */
    public StockReconcileResult reconcile(Long ticketTypeId) {
        TicketType ticketType = requireTicketType(ticketTypeId);
        Integer redisAvailableRaw = readCache(ticketTypeId);
        int dbAvailable = ticketType.getAvailableStock() == null ? 0 : ticketType.getAvailableStock();
        int derivedAvailable = (ticketType.getTotalStock() == null ? 0 : ticketType.getTotalStock())
                - (ticketType.getSoldStock() == null ? 0 : ticketType.getSoldStock())
                - (ticketType.getLockedStock() == null ? 0 : ticketType.getLockedStock());

        int redisAvailable = redisAvailableRaw == null ? -1 : redisAvailableRaw;
        // diff 定义为「Redis - DB」；Redis 未初始化（-1）时视为一致 —— 下一次访问会以 DB 重建，
        // 这不是漂移，不需要写 SET 流水刷噪声。
        int diff = redisAvailable < 0 ? 0 : redisAvailable - dbAvailable;
        boolean consistent = Math.abs(diff) <= RECONCILE_TOLERANCE;
        if (derivedAvailable != dbAvailable) {
            // DB 内部三列不自洽：这是更严重的数据问题，需人工介入，仅记录不改库
            log.error("票种库存三列不自洽：ticketTypeId={}, total={}, sold={}, locked={}, available={}",
                    ticketTypeId, ticketType.getTotalStock(), ticketType.getSoldStock(),
                    ticketType.getLockedStock(), ticketType.getAvailableStock());
        }

        if (!consistent) {
            // 以 DB 为准覆盖 Redis（覆盖而非增减：Redis 是缓存，DB 是唯一真相源）
            writeCache(ticketTypeId, dbAvailable);
            writeLog(ticketType, ticketType, StockAdjustLog.TYPE_SET, StockAdjustLog.SOURCE_SYSTEM,
                    "库存对账修正：Redis " + redisAvailable + " → DB " + dbAvailable, null, null);
            log.warn("库存对账修正：ticketTypeId={}, redis={}, db={}", ticketTypeId,
                    redisAvailable, dbAvailable);
        }
        return new StockReconcileResult(ticketTypeId, ticketType.getName(),
                redisAvailable, dbAvailable, derivedAvailable, diff, consistent);
    }

    // ==================== 供调用方使用的只读辅助 ====================

    /** 当前 Redis 缓存的可售余量；键不存在返回 {@code null}（表示「未初始化」而非 0）。 */
    public Integer redisAvailable(Long ticketTypeId) {
        return readCache(ticketTypeId);
    }

    /** 以 DB 为准重建某个票种的 Redis 缓存（供管理端改总库存后调用）。 */
    public void refreshCache(Long ticketTypeId) {
        writeCache(ticketTypeId, reloadAvailableStock(ticketTypeId));
    }

    /** 票种可售余量（以 DB 为准，Redis 只用于高并发预扣判定）。 */
    public int dbAvailable(Long ticketTypeId) {
        return reloadAvailableStock(ticketTypeId);
    }

    // ==================== 内部实现 ====================

    /** Redis 库存键：{@code biz:stock:ticket_type:{id}}（Part G 约定，只经本类读写）。 */
    private String stockKey(Long ticketTypeId) {
        return RedisPrefix.BIZ_STOCK_TICKET_TYPE + ticketTypeId;
    }

    /** 键不存在时以给定初值写入（SET NX，幂等）。 */
    private void ensureCache(Long ticketTypeId, Integer dbAvailable) {
        String key = stockKey(ticketTypeId);
        Boolean ok = redisTemplate.opsForValue().setIfAbsent(key,
                String.valueOf(dbAvailable == null ? 0 : dbAvailable),
                Duration.ofHours(STOCK_KEY_TTL_HOURS));
        if (!Boolean.TRUE.equals(ok)) {
            // 键已存在：以现值为准，不覆盖（否则会抹掉其他请求已预扣的量）
            extendTtl(key);
        }
    }

    /** 活跃票种访问时续期，避免长事务跨越 TTL 导致键中途消失。 */
    private void extendTtl(String key) {
        redisTemplate.expire(key, Duration.ofHours(STOCK_KEY_TTL_HOURS));
    }

    /** 读缓存余量；键不存在返回 null。 */
    private Integer readCache(Long ticketTypeId) {
        String raw = redisTemplate.opsForValue().get(stockKey(ticketTypeId));
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            // 缓存被外部写坏：以 DB 为准重建，返回 null 交由调用方重新初始化
            log.warn("库存缓存值非法，已视为未初始化：key={}, value={}", stockKey(ticketTypeId), raw);
            return null;
        }
    }

    /** 无条件覆盖写入缓存（对账 / 管理端改总库存后使用）。 */
    private void writeCache(Long ticketTypeId, int available) {
        redisTemplate.opsForValue().set(stockKey(ticketTypeId), String.valueOf(available),
                Duration.ofHours(STOCK_KEY_TTL_HOURS));
    }

    /** 归还 Redis 预扣；键不存在则先按 DB 现值初始化再加回，避免凭空造出可售量。 */
    private void addBackToRedis(Long ticketTypeId, int qty) {
        String key = stockKey(ticketTypeId);
        if (readCache(ticketTypeId) == null) {
            writeCache(ticketTypeId, reloadAvailableStock(ticketTypeId));
        }
        Long after = redisTemplate.execute(RELEASE_SCRIPT, List.of(key), String.valueOf(qty));
        if (after == null || after < 0) {
            // Redis 归还失败不抛异常：DB 已是真相源，下一轮 reconcile 会修正 Redis。
            // 此处若抛错会让「用户取消订单」整体失败 —— 取消订单本身已成功，不该被缓存故障连累。
            log.warn("归还 Redis 预扣失败，待对账修正：ticketTypeId={}, qty={}", ticketTypeId, qty);
        }
    }

    private TicketType requireTicketType(Long ticketTypeId) {
        TicketType ticketType = ticketTypeMapper.selectById(ticketTypeId);
        if (ticketType == null) {
            throw new BizException(CommonErrorCode.NOT_FOUND);
        }
        return ticketType;
    }

    /** 重新读 DB 可售余量（不依赖任何缓存）。 */
    private int reloadAvailableStock(Long ticketTypeId) {
        Integer available = ticketTypeMapper.selectAvailableStock(ticketTypeId);
        return available == null ? 0 : available;
    }

    /**
     * 写库存流水（<b>每次 DB 侧库存变更必写</b>，BR-STK-006/007）。
     *
     * <p>{@code changeValue} 统一记<b>可售余量的变化量</b>（正增负减），便于报表按此列聚合；
     * 锁定/售出这类「只换归属列、可售不变」的动作为 0，流水仍写（阶段可辨）。
     *
     * @param before       变更前快照
     * @param after        变更后快照
     * @param adjustType   调整类型（LOCK / UNLOCK / SELL / SET …）
     * @param source       变更来源（ORDER / PAY / CANCEL / SYSTEM）
     * @param reason       变更原因（{@code stock_adjust_log.reason} NOT NULL）
     * @param orderId      关联订单（可为 null）
     * @param operatorId   操作人 admin_user.id（系统来源为 null）
     */
    private void writeLog(TicketType before, TicketType after, String adjustType, String source,
                          String reason, Long orderId, Long operatorId) {
        int beforeAvailable = before.getAvailableStock() == null ? 0 : before.getAvailableStock();
        int afterAvailable = after.getAvailableStock() == null ? 0 : after.getAvailableStock();
        StockAdjustLog entry = new StockAdjustLog();
        entry.setTicketTypeId(after.getId());
        entry.setTicketTypeName(after.getName());
        entry.setEventId(after.getEventId());
        entry.setSessionId(after.getSessionId());
        entry.setAdjustType(adjustType);
        entry.setSource(source);
        entry.setBeforeTotalStock(before.getTotalStock());
        entry.setAfterTotalStock(after.getTotalStock());
        entry.setBeforeLockedStock(before.getLockedStock());
        entry.setAfterLockedStock(after.getLockedStock());
        entry.setBeforeAvailableStock(beforeAvailable);
        entry.setAfterAvailableStock(afterAvailable);
        entry.setChangeValue(afterAvailable - beforeAvailable);
        entry.setReason(reason);
        entry.setRelatedOrderId(orderId);
        entry.setOperatorId(operatorId);
        entry.setOperateTime(LocalDateTime.now());
        stockAdjustLogMapper.insert(entry);
    }
}