package com.manzhan.common.redis;

import org.redisson.api.RedissonClient;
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

    /**
     * 定时任务分布式锁守卫（BUSINESS-RULES §9：所有定时任务必须带 {@code biz:lock:job:*} 锁）。
     *
     * <p>放在这里而不是某个业务包：C 端与 admin 是两个独立应用、各自的
     * {@code @ComponentScan} 范围不同（C 端还要排除 {@code domain.admin..*}），
     * 而锁守卫两端都要用 —— 经自动装配提供可绕开扫描范围差异。
     *
     * <p><b>为什么只按 {@code @ConditionalOnClass} 而不加 {@code @ConditionalOnBean(RedissonClient)}</b>
     * （2026-10-12 实测踩坑）：本类声明了 {@code before = RedisAutoConfiguration}，
     * 而 RedissonClient 由 redisson starter 装配、注册时机晚于此处，
     * {@code @ConditionalOnBean} 在本自动配置求值时该 Bean 定义<b>尚未注册</b> → 条件恒假 →
     * 启动时报 {@code required a bean of type JobLockGuard that could not be found}。
     * 只按类存在判定即可：RedissonClient 的实际注入由容器在依赖解析阶段完成。
     */
    @Bean
    @ConditionalOnClass(RedissonClient.class)
    @ConditionalOnMissingBean(JobLockGuard.class)
    public JobLockGuard jobLockGuard(RedissonClient redissonClient) {
        return new JobLockGuard(redissonClient);
    }
}
