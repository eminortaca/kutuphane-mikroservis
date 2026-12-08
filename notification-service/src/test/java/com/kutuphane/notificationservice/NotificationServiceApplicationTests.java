package com.kutuphane.notificationservice;

import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.event.BorrowingEvent;
import com.kutuphane.notificationservice.repository.NotificationRepository;
import com.kutuphane.notificationservice.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class NotificationServiceApplicationTests {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private NotificationService notificationService;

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
        assertEquals("EXECUTED", executed.get("003-add-notification-event-id"));
    }

    @Test
    void eventIdUniqueConstraintAndIdempotencyShouldWorkEndToEnd() {
        String eventId = UUID.randomUUID().toString();
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_BORROWED,
                55L,
                12L,
                "Kürk Mantolu Madonna",
                3L,
                "Zeynep Kaya",
                LocalDate.now().plusDays(14),
                0.0,
                LocalDateTime.now(),
                "cid-it-1",
                eventId,
                1
        );

        Notification first = notificationService.createFromEvent(event);
        Notification second = notificationService.createFromEvent(event);

        assertNotNull(first.getId());
        assertEquals(first.getId(), second.getId());
        assertEquals(eventId, first.getEventId());

        // Veritabanı düzeyindeki uk_notifications_event_id tekil kısıtını doğrudan doğrula
        Notification duplicateDirectInsert = new Notification(
                null, 3L, "Zeynep Kaya", 55L, "Kürk Mantolu Madonna",
                NotificationType.BOOK_BORROWED, "Tekrarlı ekleme", false, LocalDateTime.now(), "cid-it-1"
        );
        duplicateDirectInsert.setEventId(eventId);

        assertThrows(DataIntegrityViolationException.class,
                () -> notificationRepository.saveAndFlush(duplicateDirectInsert));
    }
}
