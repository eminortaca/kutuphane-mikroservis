package com.kutuphane.bookservice.config;

import com.kutuphane.bookservice.dto.BookPageResponse;
import com.kutuphane.bookservice.entity.Book;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;
import java.util.Map;
import java.util.List;

// Kitap kataloğu için Redis Cache-Aside yapılandırması.
// Redis erişilemezse istekleri düşürmemek için hataları loglayıp veritabanından devam eder.
@Slf4j
@Configuration
@EnableCaching
public class RedisCacheConfig implements CachingConfigurer {

    public static final String BOOK_BY_ID_CACHE = "books:byId";
    public static final String BOOK_SEARCH_CACHE = "books:search";
    public static final String BOOK_CATEGORIES_CACHE = "books:categories";

    @Bean
    @ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis", matchIfMissing = true)
    public RedisCacheManager redisCacheManager(
            RedisConnectionFactory connectionFactory,
            @Value("${book.cache.by-id-ttl-seconds:300}") long byIdTtlSeconds,
            @Value("${book.cache.search-ttl-seconds:120}") long searchTtlSeconds) {

        RedisCacheConfiguration baseConfig = RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith("kutuphane:")
                .disableCachingNullValues()
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()));

        RedisCacheConfiguration byIdConfig = baseConfig
                .entryTtl(Duration.ofSeconds(byIdTtlSeconds))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new JacksonJsonRedisSerializer<>(Book.class)));

        RedisCacheConfiguration searchConfig = baseConfig
                .entryTtl(Duration.ofSeconds(searchTtlSeconds))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new JacksonJsonRedisSerializer<>(BookPageResponse.class)));

        RedisCacheConfiguration categoryConfig = baseConfig
                .entryTtl(Duration.ofSeconds(searchTtlSeconds))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new JacksonJsonRedisSerializer<>(List.class)));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(byIdConfig)
                .withInitialCacheConfigurations(Map.of(
                        BOOK_BY_ID_CACHE, byIdConfig,
                        BOOK_SEARCH_CACHE, searchConfig,
                        BOOK_CATEGORIES_CACHE, categoryConfig
                ))
                .build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Redis önbellek okuma hatası (veritabanından devam ediliyor): cache={}, key={}, sebep={}",
                        cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCachePutError(RuntimeException exception, Cache cache, Object key, Object value) {
                log.warn("Redis önbellek yazma hatası (işlem etkilenmedi): cache={}, key={}, sebep={}",
                        cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
                log.warn("Redis önbellek silme hatası: cache={}, key={}, sebep={}",
                        cache.getName(), key, exception.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException exception, Cache cache) {
                log.warn("Redis önbellek temizleme hatası: cache={}, sebep={}",
                        cache.getName(), exception.getMessage());
            }
        };
    }
}
