package com.kutuphane.borrowingservice.outbox;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.event.BorrowingEvent;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import com.kutuphane.borrowingservice.event.BorrowingEventType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private BorrowingEventPublisher eventPublisher;

    @Mock
    private TransactionTemplate transactionTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private OutboxRelay outboxRelay;

    @BeforeEach
    void setUp() {
        outboxRelay = new OutboxRelay(outboxEventRepository, eventPublisher, objectMapper, transactionTemplate);
        ReflectionTestUtils.setField(outboxRelay, "maxRetries", 3);
        ReflectionTestUtils.setField(outboxRelay, "initialBackoffSeconds", 5L);
        ReflectionTestUtils.setField(outboxRelay, "schedulerEnabled", true);

        lenient().when(transactionTemplate.execute(any()))
                .thenAnswer(inv -> inv.<TransactionCallback<?>>getArgument(0).doInTransaction(mock(TransactionStatus.class)));
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void relayPendingEvents_whenSendSucceeds_shouldMarkSentAndClearMdc() {
        OutboxEvent outbox = createPendingOutbox(1L, "evt-outbox-1", "cid-outbox-1", 0);
        when(outboxEventRepository.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                eq(OutboxEventStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(List.of(outbox));
        when(outboxEventRepository.findById(1L)).thenReturn(Optional.of(outbox));
        when(outboxEventRepository.save(any(OutboxEvent.class))).thenAnswer(inv -> inv.getArgument(0));

        int sentCount = outboxRelay.relayPendingEvents();

        assertEquals(1, sentCount);
        assertEquals(OutboxEventStatus.SENT, outbox.getStatus());
        assertNotNull(outbox.getSentAt());
        assertNull(outbox.getLastError());
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
        verify(eventPublisher).sendEventOrThrow(any(BorrowingEvent.class), eq(BorrowingEventPublisher.ROUTING_KEY_BORROWED));
    }

    @Test
    void relayPendingEvents_whenRabbitMqFails_shouldKeepPendingWithIncrementedRetryAndBackoff() {
        OutboxEvent outbox = createPendingOutbox(2L, "evt-outbox-2", "cid-outbox-2", 0);
        LocalDateTime before = LocalDateTime.now();
        when(outboxEventRepository.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                eq(OutboxEventStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(List.of(outbox));
        when(outboxEventRepository.findById(2L)).thenReturn(Optional.of(outbox));
        when(outboxEventRepository.save(any(OutboxEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new AmqpConnectException(new RuntimeException("RabbitMQ erişilemiyor")))
                .when(eventPublisher).sendEventOrThrow(any(BorrowingEvent.class), anyString());

        int sentCount = outboxRelay.relayPendingEvents();

        assertEquals(0, sentCount);
        assertEquals(OutboxEventStatus.PENDING, outbox.getStatus());
        assertEquals(1, outbox.getRetryCount());
        assertNotNull(outbox.getLastError());
        assertTrue(outbox.getNextAttemptAt().isAfter(before.plusSeconds(3)));
        assertNull(MDC.get(CorrelationIdFilter.MDC_KEY));
    }

    @Test
    void relayPendingEvents_whenMaxRetriesReached_shouldMarkFailed() {
        OutboxEvent outbox = createPendingOutbox(3L, "evt-outbox-3", null, 2);
        when(outboxEventRepository.findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                eq(OutboxEventStatus.PENDING), any(LocalDateTime.class)))
                .thenReturn(List.of(outbox));
        when(outboxEventRepository.findById(3L)).thenReturn(Optional.of(outbox));
        when(outboxEventRepository.save(any(OutboxEvent.class))).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new AmqpConnectException(new RuntimeException("Bağlantı reddedildi")))
                .when(eventPublisher).sendEventOrThrow(any(BorrowingEvent.class), anyString());

        int sentCount = outboxRelay.relayPendingEvents();

        assertEquals(0, sentCount);
        assertEquals(OutboxEventStatus.FAILED, outbox.getStatus());
        assertEquals(3, outbox.getRetryCount());
        assertNotNull(outbox.getLastError());
    }

    private OutboxEvent createPendingOutbox(Long id, String eventId, String correlationId, int retryCount) {
        BorrowingEvent event = new BorrowingEvent(
                BorrowingEventType.BOOK_BORROWED,
                10L,
                5L,
                "Suç ve Ceza",
                1L,
                "Ahmet Yılmaz",
                LocalDate.now().plusDays(14),
                0.0,
                LocalDateTime.now(),
                correlationId,
                eventId,
                1
        );
        OutboxEvent outbox = new OutboxEvent();
        outbox.setId(id);
        outbox.setEventId(eventId);
        outbox.setEventType(BorrowingEventType.BOOK_BORROWED.name());
        outbox.setRoutingKey(BorrowingEventPublisher.ROUTING_KEY_BORROWED);
        outbox.setPayload(objectMapper.writeValueAsString(event));
        outbox.setStatus(OutboxEventStatus.PENDING);
        outbox.setRetryCount(retryCount);
        outbox.setCreatedAt(LocalDateTime.now());
        outbox.setNextAttemptAt(LocalDateTime.now());
        return outbox;
    }
}
