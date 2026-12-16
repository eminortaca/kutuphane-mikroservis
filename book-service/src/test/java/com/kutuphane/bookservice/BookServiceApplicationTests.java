package com.kutuphane.bookservice;

import com.kutuphane.bookservice.config.DataSeeder;
import com.kutuphane.bookservice.entity.Book;
import com.kutuphane.bookservice.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BookServiceApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private DataSeeder dataSeeder;

    @Test
    void contextLoads() {
    }

    @Test
    void liquibaseMigrationsShouldBeRecorded() {
        Map<String, String> executed = new HashMap<>();
        jdbcTemplate.query("SELECT id, exectype FROM databasechangelog", rs -> {
            executed.put(rs.getString("id"), rs.getString("exectype"));
        });

        assertEquals("EXECUTED", executed.get("001-create-books-table"));
        assertEquals("EXECUTED", executed.get("002-add-books-category-index"));
    }

    @Test
    void dataSeederShouldLoadCatalogIdempotently() {
        List<Book> books = bookRepository.findAll();
        assertEquals(56, books.size());
        assertEquals(56, books.stream().map(Book::getIsbn).distinct().count());

        for (Book book : books) {
            assertNotNull(book.getTitle());
            assertFalse(book.getTitle().isBlank());
            assertNotNull(book.getAuthor());
            assertFalse(book.getAuthor().isBlank());
            assertNotNull(book.getIsbn());
            assertFalse(book.getIsbn().isBlank());
            assertNotNull(book.getCategory());
            assertFalse(book.getCategory().isBlank());
            assertNotNull(book.getPublishYear());
            assertTrue(book.getPublishYear() >= 1000 && book.getPublishYear() <= 2100);
            assertNotNull(book.getStock());
            assertTrue(book.getStock() > 0);
            assertNotNull(book.getTotalCopies());
            assertTrue(book.getTotalCopies() >= book.getStock());
        }

        dataSeeder.run();

        assertEquals(56L, bookRepository.count());
    }

}
