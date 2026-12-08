package com.kutuphane.notificationservice.event;

import com.kutuphane.notificationservice.config.CorrelationIdFilter;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BorrowingEventListenerTest {

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private BorrowingEventListener listener;

    @Test
    void handleBorrowingEvent_shouldBindCorrelationIdToMdcAndClearAfterwards() {
        BorrowingEvent event = new BorrowingEvent(
                NotificationType.BOOK_RETURNED, 7L, 1L, "Simyacı", 1L, "Ahmet Yılmaz",
                LocalDate.now(), 0.0, LocalDateTime.now(), "cid-async-77", "evt-async-77", 1);
        AtomicReference<String> mdcDuringService = new AtomicReference<>();
        when(notificationService.createFromEvent(event)).thenAnswer(inv -> {
            mdcDuringService.set(MDC.get(CorrelationIdFilter.MDC_KEY));
            return null;
        });

        listener.handleBorrowingEvent(event);

        assertEquals("cid-async-77", mdcDuringService.get());
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
        verify(notificationService).createFromEvent(event);
    }

    @Test
    void handleBorrowingEvent_whenLegacyPayloadWithoutEventId_shouldStillDelegate() {
        BorrowingEvent legacyEvent = new BorrowingEvent(
                NotificationType.BOOK_BORROWED, 8L, 2L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.now().plusDays(14), 0.0, LocalDateTime.now(), "cid-legacy-1");

        listener.handleBorrowingEvent(legacyEvent);

        assertNull(legacyEvent.eventId());
        assertNull(legacyEvent.schemaVersion());
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
        verify(notificationService).createFromEvent(legacyEvent);
    }
}
