package com.kutuphane.borrowingservice.event;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BorrowingEventPublisherTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @InjectMocks
    private BorrowingEventPublisher publisher;

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void publishBookBorrowed_shouldSendJsonEventWithCorrelationId() {
        MDC.put(CorrelationIdFilter.MDC_KEY, "cid-rabbit-01");
        Borrowing borrowing = new Borrowing(5L, 10L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.now(), LocalDate.now().plusDays(14), null, 0, 0.0, BorrowingStatus.BORROWED);

        publisher.publishBookBorrowed(borrowing);

        ArgumentCaptor<BorrowingEvent> captor = ArgumentCaptor.forClass(BorrowingEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq(BorrowingEventPublisher.EXCHANGE_NAME),
                eq(BorrowingEventPublisher.ROUTING_KEY_BORROWED),
                captor.capture());

        BorrowingEvent sent = captor.getValue();
        assertEquals(BorrowingEventType.BOOK_BORROWED, sent.eventType());
        assertEquals(5L, sent.borrowingId());
        assertEquals("1984", sent.bookTitle());
        assertEquals(1L, sent.memberId());
        assertEquals("cid-rabbit-01", sent.correlationId());
        assertNotNull(sent.eventId());
        assertDoesNotThrow(() -> UUID.fromString(sent.eventId()));
        assertEquals(1, sent.schemaVersion());
    }

    @Test
    void publishBookAvailable_shouldGenerateUniqueEventIdAndSchemaVersion() {
        Reservation reservation = new Reservation(
                9L, 10L, "1984", 2L, "Ayşe Demir",
                ReservationStatus.NOTIFIED, LocalDateTime.now(), LocalDateTime.now()
        );

        publisher.publishBookAvailable(reservation);

        ArgumentCaptor<BorrowingEvent> captor = ArgumentCaptor.forClass(BorrowingEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq(BorrowingEventPublisher.EXCHANGE_NAME),
                eq(BorrowingEventPublisher.ROUTING_KEY_AVAILABLE),
                captor.capture());

        BorrowingEvent sent = captor.getValue();
        assertEquals(BorrowingEventType.BOOK_AVAILABLE, sent.eventType());
        assertEquals(9L, sent.borrowingId());
        assertNotNull(sent.eventId());
        assertDoesNotThrow(() -> UUID.fromString(sent.eventId()));
        assertEquals(1, sent.schemaVersion());
    }

    @Test
    void publishBookReturned_whenRabbitMqDown_shouldNotThrow() {
        Borrowing borrowing = new Borrowing(5L, 10L, "1984", 1L, "Ahmet Yılmaz",
                LocalDate.now().minusDays(3), LocalDate.now().plusDays(11), LocalDate.now(), 0, 0.0, BorrowingStatus.RETURNED);
        doThrow(new AmqpConnectException(new RuntimeException("Connection refused")))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

        assertDoesNotThrow(() -> publisher.publishBookReturned(borrowing));
    }
}
