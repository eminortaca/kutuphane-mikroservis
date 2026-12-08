package com.kutuphane.borrowingservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BorrowingServiceApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void contextLoads() {
    }

    @Test
    void liquibaseMigrationsShouldBeRecorded() {
        Map<String, String> executed = new HashMap<>();
        jdbcTemplate.query("SELECT id, exectype FROM databasechangelog", rs -> {
            executed.put(rs.getString("id"), rs.getString("exectype"));
        });

        // Sıfır veritabanında tablo oluşturma ve indeksler EXECUTED, eski sütun tamamlama adımları MARK_RAN olur
        assertEquals("EXECUTED", executed.get("001-create-borrowings-table"));
        assertEquals("EXECUTED", executed.get("001-create-reservations-table"));
        assertEquals("MARK_RAN", executed.get("002-add-borrowings-late-fee-paid"));
        assertEquals("MARK_RAN", executed.get("002-add-reservations-expires-at"));
        assertEquals("MARK_RAN", executed.get("002-add-reservations-version"));
        assertEquals("EXECUTED", executed.get("003-add-borrowings-status-index"));
        assertEquals("EXECUTED", executed.get("003-add-borrowings-member-status-index"));
        assertEquals("EXECUTED", executed.get("003-add-borrowings-book-status-index"));
        assertEquals("EXECUTED", executed.get("003-add-reservations-book-status-created-index"));
        assertEquals("EXECUTED", executed.get("003-add-reservations-member-status-index"));
        assertEquals("EXECUTED", executed.get("003-add-reservations-status-expires-index"));
        assertEquals("EXECUTED", executed.get("004-create-outbox-events-table"));
        assertEquals("EXECUTED", executed.get("004-add-outbox-events-poll-index"));
    }

}
