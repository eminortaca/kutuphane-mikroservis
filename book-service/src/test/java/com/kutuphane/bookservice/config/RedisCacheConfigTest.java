package com.kutuphane.bookservice.config;

import com.kutuphane.bookservice.dto.BookPageResponse;
import com.kutuphane.bookservice.dto.BookResponse;
import com.kutuphane.bookservice.entity.Book;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RedisCacheConfigTest {

    @Test
    void bookSerializer_shouldRoundTripBookEntity() {
        JacksonJsonRedisSerializer<Book> serializer = new JacksonJsonRedisSerializer<>(Book.class);
        Book original = new Book(7L, "Suç ve Ceza", "Dostoyevski", "978-01", "Roman", 1866, 3, 4);

        byte[] bytes = serializer.serialize(original);
        Book restored = serializer.deserialize(bytes);

        assertNotNull(restored);
        assertEquals(7L, restored.getId());
        assertEquals("Suç ve Ceza", restored.getTitle());
        assertEquals("Dostoyevski", restored.getAuthor());
        assertEquals(3, restored.getStock());
        assertEquals(4, restored.getTotalCopies());
    }

    @Test
    void bookPageSerializer_shouldRoundTripRecordDto() {
        JacksonJsonRedisSerializer<BookPageResponse> serializer =
                new JacksonJsonRedisSerializer<>(BookPageResponse.class);
        BookResponse item = new BookResponse(1L, "1984", "George Orwell", "978-02", "Distopya", 1949, 5, 5, 5);
        BookPageResponse original = new BookPageResponse(List.of(item), 12L, 2);

        byte[] bytes = serializer.serialize(original);
        BookPageResponse restored = serializer.deserialize(bytes);

        assertNotNull(restored);
        assertEquals(12L, restored.totalElements());
        assertEquals(2, restored.totalPages());
        assertEquals(1, restored.items().size());
        assertEquals("1984", restored.items().get(0).title());
        assertEquals(5, restored.items().get(0).availableCopies());
    }

    @Test
    @SuppressWarnings("unchecked")
    void categoriesSerializer_shouldRoundTripList() {
        JacksonJsonRedisSerializer<List> serializer = new JacksonJsonRedisSerializer<>(List.class);
        List<String> original = List.of("Distopya", "Roman");

        byte[] bytes = serializer.serialize(original);
        List<String> restored = serializer.deserialize(bytes);

        assertNotNull(restored);
        assertEquals(List.of("Distopya", "Roman"), restored);
    }

    @Test
    void cacheErrorHandler_shouldSwallowExceptionsGracefully() {
        RedisCacheConfig config = new RedisCacheConfig();
        CacheErrorHandler errorHandler = config.errorHandler();
        Cache cache = new ConcurrentMapCache(RedisCacheConfig.BOOK_BY_ID_CACHE);
        RuntimeException redisDown = new RuntimeException("Redis connection refused");

        assertDoesNotThrow(() -> errorHandler.handleCacheGetError(redisDown, cache, 1L));
        assertDoesNotThrow(() -> errorHandler.handleCachePutError(redisDown, cache, 1L, "val"));
        assertDoesNotThrow(() -> errorHandler.handleCacheEvictError(redisDown, cache, 1L));
        assertDoesNotThrow(() -> errorHandler.handleCacheClearError(redisDown, cache));
    }
}
