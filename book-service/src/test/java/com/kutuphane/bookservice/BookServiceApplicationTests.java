package com.kutuphane.bookservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BookServiceApplicationTests {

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

        assertEquals("EXECUTED", executed.get("001-create-books-table"));
        assertEquals("EXECUTED", executed.get("002-add-books-category-index"));
    }

}
