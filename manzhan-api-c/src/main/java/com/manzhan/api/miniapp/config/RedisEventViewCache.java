package com.manzhan.api.miniapp.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.CollectionType;
import com.manzhan.domain.event.service.EventBrowseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * 活动浏览缓存的 <b>Redis 实现</b>（C 端注入给 {@link EventBrowseService}）。
 *
 * <h3>★ 2026-10-14：把「只定义不实现」的缓存补上</h3>
 * <p>{@code EventBrowseService} 此前已有 cache key、TTL、{@code evictCaches} 等一整套
 * 缓存<em>脚手架</em>，但既没有实现类、也没有任何 {@code set/get} 调用 ——
 * 活动详情/场次/票种全部直查 DB。本类补上实现，并由
 * {@link EventBrowseService#setViewCache} 注入。
 *
 * <h3>三个设计要点</h3>
 * <ol>
 *   <li><b>序列化在本层完成</b>：domain 层不持有 JSON 库，只声明「按 key 存取对象」。
 *       这也是为什么 {@code ViewCache} 是接口而不是直接注入 {@code RedisTemplate}。</li>
 *   <li><b>任何异常都不外抛</b>：读失败返回 {@code null}（上层降级为直查 DB），
 *       写失败只记日志。缓存是加速手段，不是正确性依赖 —— 缓存坏了不能让用户打不开活动页。</li>
 *   <li><b>用 Spring Boot 默认的 {@code ObjectMapper}</b>：它已注册 {@code JavaTimeModule}
 *       且关闭了时间戳序列化，因此 {@code LocalDateTime} 字段会以 ISO-8601 存取，
 *       与本项目 DTO 的对外格式一致。</li>
 * </ol>
 *
 * <h3>URL 一致性</h3>
 * <p>缓存的值是视图对象（含 {@code coverUrl} 等），与直接查库返回的是同一套 DTO，
 * 不存在「缓存版与直查版字段不一致」的问题。
 */
@Component
public class RedisEventViewCache implements EventBrowseService.ViewCache {

    private static final Logger log = LoggerFactory.getLogger(RedisEventViewCache.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisEventViewCache(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public <T> T get(String key, Class<T> type) {
        String raw = readRaw(key);
        if (raw == null) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, type);
        } catch (Exception ex) {
            // 反序列化失败通常意味着 DTO 结构变了而旧缓存还在：删掉它，让上层回源重建
            log.warn("活动缓存反序列化失败，删除该 key：key={}", key, ex);
            safeDelete(key);
            return null;
        }
    }

    @Override
    public <T> List<T> getList(String key, Class<T> elementType) {
        String raw = readRaw(key);
        if (raw == null) {
            return null;
        }
        try {
            CollectionType listType = objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, elementType);
            return objectMapper.readValue(raw, listType);
        } catch (Exception ex) {
            log.warn("活动列表缓存反序列化失败，删除该 key：key={}", key, ex);
            safeDelete(key);
            return null;
        }
    }

    @Override
    public void put(String key, Object value, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (Exception ex) {
            log.warn("写活动缓存失败（不影响本次返回）：key={}", key, ex);
        }
    }

    @Override
    public void delete(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        redisTemplate.delete(Arrays.asList(keys));
    }

    // ==================== 内部 ====================

    private String readRaw(String key) {
        try {
            String raw = redisTemplate.opsForValue().get(key);
            return raw == null || raw.isBlank() ? null : raw;
        } catch (Exception ex) {
            log.warn("读活动缓存失败（Redis 异常），降级直查 DB：key={}", key, ex);
            return null;
        }
    }

    private void safeDelete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (Exception ex) {
            log.warn("删除活动缓存失败：key={}", key, ex);
        }
    }
}
