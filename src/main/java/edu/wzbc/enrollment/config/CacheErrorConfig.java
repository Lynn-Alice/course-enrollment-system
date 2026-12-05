package edu.wzbc.enrollment.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Configuration;

/**
 * Redis 出问题时，缓存"放行"：读不到就当没命中，直接去查数据库；写不进去、清不掉就只打一条警告。
 * 和限流层的原则一样：缓存是加速手段，不能因为它坏了，让所有人都打不开页面。
 */
@Slf4j
@Configuration
public class CacheErrorConfig implements CachingConfigurer {

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                log.warn("读取缓存失败，改为直接查库：cache={}, key={}, 原因={}", cache.getName(), key, e.toString());
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                log.warn("写入缓存失败，忽略：cache={}, key={}, 原因={}", cache.getName(), key, e.toString());
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                log.warn("清除缓存失败，只能等它自己过期：cache={}, key={}, 原因={}", cache.getName(), key, e.toString());
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                log.warn("清空缓存失败，只能等它自己过期：cache={}, 原因={}", cache.getName(), e.toString());
            }
        };
    }
}
