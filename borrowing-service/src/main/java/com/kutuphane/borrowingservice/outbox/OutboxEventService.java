package com.kutuphane.borrowingservice.outbox;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.event.BorrowingEvent;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import com.kutuphane.borrowingservice.event.BorrowingEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.UUID;

// Ödünç ve rezervasyon olaylarını RabbitMQ yerine önce aynı DB transaction'ı içindeki outbox_events tablosuna yazar.
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxEventService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OutboxEvent enqueueBookBorrowed(Borrowing borrowing) {
        return enqueueBorrowingEvent(BorrowingEventType.BOOK_BORROWED,
                BorrowingEventPublisher.ROUTING_KEY_BORROWED, borrowing);
    }

    public OutboxEvent enqueueBookReturned(Borrowing borrowing) {
        return enqueueBorrowingEvent(BorrowingEventType.BOOK_RETURNED,
                BorrowingEventPublisher.ROUTING_KEY_RETURNED, borrowing);
    }

    public OutboxEvent enqueueBookOverdue(Borrowing borrowing) {
        return enqueueBorrowingEvent(BorrowingEventType.BOOK_OVERDUE,
                BorrowingEventPublisher.ROUTING_KEY_OVERDUE, borrowing);
    }

    public OutboxEvent enqueueBookAvailable(Reservation reservation) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        BorrowingEvent event = new BorrowingEvent(
                BorrowingEventType.BOOK_AVAILABLE,
                reservation.getId(),
                reservation.getBookId(),
                reservation.getBookTitle(),
                reservation.getMemberId(),
                reservation.getMemberName(),
                null,
                0.0,
                LocalDateTime.now(),
                correlationId,
                UUID.randomUUID().toString(),
                BorrowingEventPublisher.CURRENT_SCHEMA_VERSION
        );
        return saveEvent(event, BorrowingEventPublisher.ROUTING_KEY_AVAILABLE);
    }

    private OutboxEvent enqueueBorrowingEvent(BorrowingEventType eventType, String routingKey, Borrowing borrowing) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        BorrowingEvent event = new BorrowingEvent(
                eventType,
                borrowing.getId(),
                borrowing.getBookId(),
                borrowing.getBookTitle(),
                borrowing.getMemberId(),
                borrowing.getBorrowerName(),
                borrowing.getDueDate(),
                borrowing.getLateFee(),
                LocalDateTime.now(),
                correlationId,
                UUID.randomUUID().toString(),
                BorrowingEventPublisher.CURRENT_SCHEMA_VERSION
        );
        return saveEvent(event, routingKey);
    }

    private OutboxEvent saveEvent(BorrowingEvent event, String routingKey) {
        String payload = objectMapper.writeValueAsString(event);
        LocalDateTime now = LocalDateTime.now();

        OutboxEvent outbox = new OutboxEvent();
        outbox.setEventId(event.eventId());
        outbox.setEventType(event.eventType().name());
        outbox.setRoutingKey(routingKey);
        outbox.setPayload(payload);
        outbox.setStatus(OutboxEventStatus.PENDING);
        outbox.setRetryCount(0);
        outbox.setCreatedAt(now);
        outbox.setNextAttemptAt(now);

        OutboxEvent saved = outboxEventRepository.save(outbox);
        log.debug("Outbox olayı kaydedildi: id={}, eventId={}, type={}",
                saved.getId(), saved.getEventId(), saved.getEventType());
        return saved;
    }
}
