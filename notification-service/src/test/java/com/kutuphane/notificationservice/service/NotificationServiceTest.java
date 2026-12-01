package com.kutuphane.notificationservice.service;

import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.event.BorrowingEvent;
import com.kutuphane.notificationservice.exception.NotificationAccessDeniedException;
import com.kutuphane.notificationservice.exception.NotificationNotFoundException;
import com.kutuphane.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void createFromEvent_whenBookBorrowed_shouldSaveUnreadNotificationWithDueDate() {
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_BORROWED, 10L, 2L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.of(2026, 12, 10), 0.0, LocalDateTime.now(), "cid-100");
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(1L);
            return n;
        });

        Notification saved = notificationService.createFromEvent(event);

        assertEquals(1L, saved.getId());
        assertEquals(NotificationType.BOOK_BORROWED, saved.getType());
        assertFalse(saved.isRead());
        assertEquals("cid-100", saved.getCorrelationId());
        assertTrue(saved.getMessage().contains("1984"));
        assertTrue(saved.getMessage().contains("2026-12-10"));
    }

    @Test
    void createFromEvent_whenBookOverdue_shouldIncludeLateFeeInMessage() {
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_OVERDUE, 11L, 3L, "Suç ve Ceza", 1L, "Ahmet Yılmaz",
                LocalDate.of(2026, 11, 20), 25.0, LocalDateTime.now(), "cid-101");
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        Notification saved = notificationService.createFromEvent(event);

        assertEquals(NotificationType.BOOK_OVERDUE, saved.getType());
        assertTrue(saved.getMessage().contains("Suç ve Ceza"));
        assertTrue(saved.getMessage().contains("25"));
    }

    @Test
    void createFromEvent_whenBookAvailable_shouldBuildAvailabilityMessage() {
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_AVAILABLE, 7L, 2L, "1984", 2L, "Ayşe Demir",
                null, 0.0, LocalDateTime.now(), "cid-res-7");
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        Notification saved = notificationService.createFromEvent(event);

        assertEquals(NotificationType.BOOK_AVAILABLE, saved.getType());
        assertTrue(saved.getMessage().contains("1984"));
        assertTrue(saved.getMessage().contains("rezerve"));
    }

    @Test
    void markAsRead_whenMemberDoesNotOwnNotification_shouldThrowAccessDenied() {
        Notification existing = new Notification(1L, 1L, "Ahmet Yılmaz", 10L, "1984",
                NotificationType.BOOK_BORROWED, "Mesaj", false, LocalDateTime.now(), "cid-100");
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(existing));

        assertThrows(NotificationAccessDeniedException.class,
                () -> notificationService.markAsRead(1L, "MEMBER", 2L));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAsRead_whenOwnerMember_shouldUpdateReadFlag() {
        Notification existing = new Notification(1L, 1L, "Ahmet Yılmaz", 10L, "1984",
                NotificationType.BOOK_BORROWED, "Mesaj", false, LocalDateTime.now(), "cid-100");
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(existing));
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        Notification updated = notificationService.markAsRead(1L, "MEMBER", 1L);

        assertTrue(updated.isRead());
        verify(notificationRepository).save(existing);
    }

    @Test
    void markAsRead_whenNotFound_shouldThrowNotFound() {
        when(notificationRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(NotificationNotFoundException.class,
                () -> notificationService.markAsRead(99L, "ADMIN", null));
    }
}
