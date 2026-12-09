package com.kutuphane.notificationservice.service;

import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.event.BorrowingEvent;
import com.kutuphane.notificationservice.exception.NotificationAccessDeniedException;
import com.kutuphane.notificationservice.exception.NotificationNotFoundException;
import com.kutuphane.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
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
                LocalDate.of(2026, 12, 10), 0.0, LocalDateTime.now(), "cid-100", "evt-100", 1);
        when(notificationRepository.findByEventId("evt-100")).thenReturn(Optional.empty());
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
        assertEquals("evt-100", saved.getEventId());
        assertTrue(saved.getMessage().contains("1984"));
        assertTrue(saved.getMessage().contains("2026-12-10"));
    }

    @Test
    void createFromEvent_whenSameEventIdArrivesTwice_shouldReturnExistingWithoutSaving() {
        Notification existing = new Notification(10L, 1L, "Ahmet Yılmaz", 10L, "1984",
                NotificationType.BOOK_BORROWED, "Mevcut bildirim", false, LocalDateTime.now(), "cid-100");
        existing.setEventId("evt-dup-1");

        BorrowingEvent duplicateEvent = new BorrowingEvent(
                NotificationType.BOOK_BORROWED, 10L, 2L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.of(2026, 12, 10), 0.0, LocalDateTime.now(), "cid-100", "evt-dup-1", 1);
        when(notificationRepository.findByEventId("evt-dup-1")).thenReturn(Optional.of(existing));

        Notification result = notificationService.createFromEvent(duplicateEvent);

        assertSame(existing, result);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void createFromEvent_whenConcurrentDuplicateThrowsDataIntegrityViolation_shouldReturnExisting() {
        Notification existing = new Notification(11L, 1L, "Ahmet Yılmaz", 10L, "1984",
                NotificationType.BOOK_BORROWED, "Eşzamanlı kayıt", false, LocalDateTime.now(), "cid-100");
        existing.setEventId("evt-race-1");

        BorrowingEvent raceEvent = new BorrowingEvent(
                NotificationType.BOOK_BORROWED, 10L, 2L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.of(2026, 12, 10), 0.0, LocalDateTime.now(), "cid-100", "evt-race-1", 1);

        when(notificationRepository.findByEventId("evt-race-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(notificationRepository.save(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("uk_notifications_event_id"));

        Notification result = notificationService.createFromEvent(raceEvent);

        assertSame(existing, result);
        verify(notificationRepository).save(any(Notification.class));
        verify(notificationRepository, times(2)).findByEventId("evt-race-1");
    }

    @Test
    void createFromEvent_whenDataIntegrityViolationAndNotFound_shouldRethrow() {
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_BORROWED, 10L, 2L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.of(2026, 12, 10), 0.0, LocalDateTime.now(), "cid-100", "evt-err-1", 1);

        when(notificationRepository.findByEventId("evt-err-1")).thenReturn(Optional.empty());
        when(notificationRepository.save(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("other constraint"));

        assertThrows(DataIntegrityViolationException.class,
                () -> notificationService.createFromEvent(event));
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

    @Test
    void getNotificationsPaged_shouldClampPageAndSize() {
        when(notificationRepository.findByMemberIdAndReadFalseOrderByCreatedAtDesc(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        Page<Notification> result = notificationService.getNotifications(1L, true, -3, 300);

        assertNotNull(result);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationRepository).findByMemberIdAndReadFalseOrderByCreatedAtDesc(eq(1L), captor.capture());
        assertEquals(0, captor.getValue().getPageNumber());
        assertEquals(100, captor.getValue().getPageSize());
    }
}
