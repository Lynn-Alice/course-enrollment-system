package edu.wzbc.enrollment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

import java.time.Duration;

/**
 * 缓存层的配置：用 Spring 的缓存抽象（@Cacheable、@CacheEvict），底层存在 Redis 里。
 * <p>
 * 总开关 traffic.cache.enabled 决定用哪一个 CacheManager：
 * - true：RedisCacheManager，缓存真的生效；
 * - false：NoOpCacheManager，"什么都不缓存"，@Cacheable 的方法每次都会真正执行，@CacheEvict 什么也不做。
 * 所以关掉开关后，业务代码一行都不用改，就是原来的"每次查库"。
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /** 缓存的名字。Redis 里的键形如 cache:batches:2024（2024 是年级） */
    public static final String BATCHES = "batches";

    @Bean
    @ConditionalOnProperty(prefix = "traffic.cache", name = "enabled", havingValue = "true")
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory,
                                          TrafficCacheProperties props) {
        RedisCacheConfiguration config = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(Duration.ofSeconds(props.getTtlSeconds()))    // 到时间自动过期
                .computePrefixWith(cacheName -> "cache:" + cacheName + ":")
                // 值用 JDK 序列化，所以被缓存的对象要实现 Serializable
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(RedisSerializer.java(getClass().getClassLoader())));
        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(config)
                .build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "traffic.cache", name = "enabled", havingValue = "false", matchIfMissing = true)
    public CacheManager noOpCacheManager() {
        return new NoOpCacheManager();
    }
}
