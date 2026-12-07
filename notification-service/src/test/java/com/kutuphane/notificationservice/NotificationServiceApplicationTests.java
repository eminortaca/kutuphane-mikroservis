package com.kutuphane.notificationservice;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
class NotificationServiceApplicationTests {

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

        assertEquals("EXECUTED", executed.get("001-create-notifications-table"));
        assertEquals("EXECUTED", executed.get("002-add-notifications-created-at-index"));
        assertEquals("EXECUTED", executed.get("002-add-notifications-member-read-created-index"));
        assertEquals("EXECUTED", executed.get("002-add-notifications-read-created-index"));
    }
}
