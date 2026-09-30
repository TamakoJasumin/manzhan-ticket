package com.manzhan.api.admin.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * 管理端 Spring Cache 配置（Redis 后端）。
 *
 * <p>用途：把「菜单 / 权限这类静态配置」的结果缓存起来，避免每次请求都查库
 * （见 {@code AdminRbacService#menuTreeOf}）。缓存落在 Redis，保证多实例部署时
 * 菜单 / 角色变更经 {@code @CacheEvict} 后各实例都能立刻读到新树。
 *
 * <p>序列化沿用项目约定：key 用 String、value 用 JSON（可读、可排查），
 * 与 {@code com.manzhan.common.redis.RedisConfig} 中的 {@code redisTemplate} 一致。
 *
 * <p>key 前缀统一为 {@code admin:cache:}，与 RedisPrefix 的约定（admin: / biz: / c:）对齐。
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /** 导航菜单缓存兜底 TTL：菜单极少变更，主要靠 @CacheEvict 主动失效；TTL 只是双保险。 */
    private static final Duration NAV_MENU_TTL = Duration.ofMinutes(30);

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                          ObjectMapper objectMapper) {
        GenericJackson2JsonRedisSerializer valueSerializer =
                new GenericJackson2JsonRedisSerializer(objectMapper);

        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(NAV_MENU_TTL)
                .prefixCacheNameWith("admin:cache:")
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(valueSerializer));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .build();
    }
}
