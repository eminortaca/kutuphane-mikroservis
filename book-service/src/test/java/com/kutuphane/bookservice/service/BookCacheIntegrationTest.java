package com.kutuphane.bookservice.service;

import com.kutuphane.bookservice.config.RedisCacheConfig;
import com.kutuphane.bookservice.dto.BookPageResponse;
import com.kutuphane.bookservice.dto.BookRequest;
import com.kutuphane.bookservice.entity.Book;
import com.kutuphane.bookservice.repository.BookRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BookCacheIntegrationTest {

    @Autowired
    private BookService bookService;

    @Autowired
    private CacheManager cacheManager;

    @MockitoSpyBean
    private BookRepository bookRepository;

    @BeforeEach
    void clearCaches() {
        Cache byId = cacheManager.getCache(RedisCacheConfig.BOOK_BY_ID_CACHE);
        if (byId != null) {
            byId.clear();
        }
        Cache search = cacheManager.getCache(RedisCacheConfig.BOOK_SEARCH_CACHE);
        if (search != null) {
            search.clear();
        }
        Cache categories = cacheManager.getCache(RedisCacheConfig.BOOK_CATEGORIES_CACHE);
        if (categories != null) {
            categories.clear();
        }
        reset(bookRepository);
    }

    @Test
    void getBookById_shouldHitCacheOnSecondCallAndEvictOnStockChange() {
        Book firstBook = bookService.searchBooks(null, null, null, 0, 10).items().stream()
                .findFirst()
                .map(dto -> bookRepository.findById(dto.id()).orElseThrow())
                .orElseThrow();
        Long bookId = firstBook.getId();
        int initialStock = firstBook.getStock();

        clearCaches();

        Book firstCall = bookService.getBookById(bookId);
        Book secondCall = bookService.getBookById(bookId);

        assertEquals(initialStock, firstCall.getStock());
        assertEquals(initialStock, secondCall.getStock());
        verify(bookRepository, times(1)).findById(bookId);

        // Stok düşümü cache'i temizlemeli; sonraki getBookById güncel stoğu DB'den okumalı
        bookService.decreaseStock(bookId);
        reset(bookRepository);

        Book afterDecrease = bookService.getBookById(bookId);
        assertEquals(initialStock - 1, afterDecrease.getStock());
        verify(bookRepository, times(1)).findById(bookId);

        // Diğer testleri etkilememek için stoğu geri al
        bookService.increaseStock(bookId);
    }

    @Test
    void searchBooks_shouldHitCacheOnSecondCallAndEvictOnCreateBook() {
        BookPageResponse first = bookService.searchBooks("CacheTestUnique", null, null, 0, 10);
        BookPageResponse second = bookService.searchBooks("  cachetestunique ", null, null, 0, 10);

        assertEquals(0, first.totalElements());
        assertEquals(0, second.totalElements());

        // Bu spesifik arama için repository'nin sadece 1 kez çağrıldığını doğrula
        verify(bookRepository, times(1))
                .searchBooks(eq("CacheTestUnique"), isNull(), isNull(), eq(PageRequest.of(0, 10)));

        Book created = bookService.createBook(new BookRequest(
                "CacheTestUnique Kitap",
                "Test Yazar",
                "978-999-888-777-1",
                "Test",
                2026,
                2,
                2
        ));

        BookPageResponse afterCreate = bookService.searchBooks("CacheTestUnique", null, null, 0, 10);
        assertEquals(1, afterCreate.totalElements());
        assertEquals(created.getId(), afterCreate.items().get(0).id());

        // Temizlik
        bookService.deleteBook(created.getId());
    }

    @Test
    void getCategories_shouldHitCacheOnSecondCallAndEvictOnCreateBook() {
        List<String> first = bookService.getCategories();
        List<String> second = bookService.getCategories();

        assertEquals(first, second);
        verify(bookRepository, times(1)).findDistinctCategories();

        Book created = bookService.createBook(new BookRequest(
                "Kategori Cache Test",
                "Test Yazar",
                "978-999-888-777-2",
                "ZCacheKategori",
                2026,
                1,
                1
        ));

        List<String> afterCreate = bookService.getCategories();
        assertTrue(afterCreate.contains("ZCacheKategori"));
        verify(bookRepository, times(2)).findDistinctCategories();

        bookService.deleteBook(created.getId());
    }
}
