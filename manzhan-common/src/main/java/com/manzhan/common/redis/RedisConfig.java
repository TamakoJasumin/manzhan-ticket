package com.manzhan.common.redis;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis 序列化配置。
 *
 * <p>Spring Boot 默认的 {@code RedisTemplate} 使用 JDK 序列化，存入 Redis 的内容
 * 用 {@code redis-cli} 看到的是乱码，排查问题极其痛苦。此处改为
 * key = String、value = JSON，保证可读。
 *
 * <p>顺序上排在 Spring Boot 的 {@link RedisAutoConfiguration} 之前，并带
 * {@code @ConditionalOnMissingBean}，因此不会与默认实现冲突（默认实现会自动退让）。
 *
 * <p><b>安全提示</b>：{@code GenericJackson2JsonRedisSerializer} 会在 JSON 中写入
 * {@code @class} 类型信息，反序列化时会按该类型实例化对象。因此<b>只能缓存本项目自有类型，
 * 严禁把外部不可信输入原样投入 Redis</b>，否则可能构成反序列化攻击面。
 */
@AutoConfiguration(before = RedisAutoConfiguration.class)
@ConditionalOnClass(RedisConnectionFactory.class)
public class RedisConfig {

    @Bean
    @ConditionalOnMissingBean(name = "redisTemplate")
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        StringRedisSerializer keySerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer valueSerializer = new GenericJackson2JsonRedisSerializer();

        template.setKeySerializer(keySerializer);
        template.setHashKeySerializer(keySerializer);
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        template.afterPropertiesSet();
        return template;
    }
}
