package com.manzhan.domain.order.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.manzhan.common.constant.RedisPrefix;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 订单「票种 × 序号 → 实名」的绑定暂存（下单写、出票读）。
 *
 * <h3>为什么需要它</h3>
 * 实名只落票级（{@code ticket.realname_id}），{@code order_item} 表<b>不存实名</b>
 * （ARCHITECTURE.md（数据模型篇） 8.3 C3 的明确设计：订单不绑实名）。但出票时必须知道
 * 「这张票绑哪个实名」—— 否则无法满足「一人一票一证」与核销时的人证一致性比对。
 *
 * <p>本批（T02）<b>不新增 Flyway 迁移</b>，故不能给 {@code order_item} 加列；
 * 契约也未提供「出票前补录实名」的接口。故采用 Redis 暂存：
 * <ul>
 *   <li>下单成功时写入 {@code c:order:realnames:{orderId}}；</li>
 *   <li>支付回调出票时按「明细序号」顺序取回。</li>
 * </ul>
 *
 * <h3>TTL 口径</h3>
 * TTL 取 <b>订单支付超时窗口 + 24 小时缓冲</b>：正常「下单 → 支付」在 15 分钟内完成；
 * 24 小时缓冲覆盖「下单后第二天才支付」与「关单后补支付」（BR-PAY-005）的场景。
 * 超出 TTL 仍未支付的订单本就已被超时关单任务关闭，不会走到出票。
 *
 * <p><b>已知风险（需在 T05 联调时确认）</b>：Redis 数据丢失会导致该订单<b>无法出票</b>
 * （支付回调返回 FAIL 触发微信重推，重推仍失败需人工介入）。
 * 彻底解法是新增 V12 迁移给 {@code order_item} 加 {@code realname_ids} JSON 列 ——
 * 本批受「严禁改动 V1~V11」与「本批不新增迁移」约束，故未做，已列入遗留项上报。
 */
@Component
public class OrderRealnameBindingStore {

    private static final Logger log = LoggerFactory.getLogger(OrderRealnameBindingStore.class);

    /** 绑定键：{@code c:order:realnames:{orderId}} */
    private static final String KEY_PREFIX = RedisPrefix.C + "order:realnames:";

    /** TTL：支付超时窗口 + 24 小时缓冲 */
    private static final Duration TTL = Duration.ofHours(48);

    /** 序列键分隔符（明细内第几张票 → 实名 id） */
    private static final String ITEM_SEPARATOR = ":";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public OrderRealnameBindingStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 写入订单的实名绑定。
     *
     * @param orderId         订单 id
     * @param ticketTypeIdSeq 「票种 id → 该票种下的实名 id 列表（按出票顺序）」
     */
    public void save(Long orderId, Map<Long, List<Long>> ticketTypeIdSeq) {
        if (orderId == null || ticketTypeIdSeq == null || ticketTypeIdSeq.isEmpty()) {
            return;
        }
        Map<String, List<Long>> payload = new LinkedHashMap<>();
        ticketTypeIdSeq.forEach((ticketTypeId, realnameIds) ->
                payload.put(String.valueOf(ticketTypeId), List.copyOf(realnameIds)));
        try {
            redisTemplate.opsForValue().set(KEY_PREFIX + orderId,
                    objectMapper.writeValueAsString(payload), TTL);
        } catch (Exception ex) {
            // 写失败必须让下单整体失败：否则用户付了钱却出不了票，
            // 且此时已无补救入口（订单已返回给前端）
            throw new IllegalStateException("写入订单实名绑定失败", ex);
        }
    }

    /**
     * 读取某票种在出票顺序上的实名 id 列表。
     *
     * @return 列表；无绑定时返回空列表（调用方据此抛 40214 回滚出票）
     */
    public List<Long> realnamesOf(Long orderId, Long ticketTypeId) {
        if (orderId == null || ticketTypeId == null) {
            return List.of();
        }
        String raw = redisTemplate.opsForValue().get(KEY_PREFIX + orderId);
        if (raw == null || raw.isBlank()) {
            log.warn("订单实名绑定已过期或缺失，无法出票：orderId={}, ticketTypeId={}", orderId, ticketTypeId);
            return List.of();
        }
        try {
            Map<String, List<Long>> payload = objectMapper.readValue(raw,
                    new TypeReference<LinkedHashMap<String, List<Long>>>() {
                    });
            List<Long> ids = payload.get(String.valueOf(ticketTypeId));
            return ids == null ? List.of() : List.copyOf(ids);
        } catch (Exception ex) {
            log.error("解析订单实名绑定失败：orderId={}", orderId, ex);
            return List.of();
        }
    }

    /** 读取整单绑定（排障用）。 */
    public Map<Long, List<Long>> allOf(Long orderId) {
        String raw = redisTemplate.opsForValue().get(KEY_PREFIX + orderId);
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, List<Long>> payload = objectMapper.readValue(raw,
                    new TypeReference<LinkedHashMap<String, List<Long>>>() {
                    });
            Map<Long, List<Long>> result = new LinkedHashMap<>();
            payload.forEach((key, value) -> result.put(Long.valueOf(key), value));
            return result;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    /** 订单关闭后清理绑定（省内存，非必需）。 */
    public void evict(Long orderId) {
        if (orderId != null) {
            redisTemplate.delete(KEY_PREFIX + orderId);
        }
    }

    /** 实名序列拼接（供日志与排障展示）。 */
    public static String describe(List<Long> realnameIds) {
        if (realnameIds == null || realnameIds.isEmpty()) {
            return "";
        }
        List<String> parts = new ArrayList<>(realnameIds.size());
        realnameIds.forEach(id -> parts.add(String.valueOf(id)));
        return String.join(ITEM_SEPARATOR, parts);
    }

    /** TTL 暴露给测试与运维查询。 */
    public static Duration ttl() {
        return TTL;
    }

    /** 键前缀暴露给排障命令使用。 */
    public static String keyOf(Long orderId) {
        return KEY_PREFIX + orderId;
    }
}