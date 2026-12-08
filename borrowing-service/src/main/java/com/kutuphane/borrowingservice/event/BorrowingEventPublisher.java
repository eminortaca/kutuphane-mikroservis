package com.kutuphane.borrowingservice.event;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.Reservation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.UUID;

// Ödünç alma, iade, gecikme ve rezervasyon müsaitlik olaylarını RabbitMQ exchange'ine yayınlar.
// RabbitMQ erişilemez durumda olsa bile ana iş akışını bozmaz; yalnızca uyarı logu yazar.
@Slf4j
@Component
@RequiredArgsConstructor
public class BorrowingEventPublisher {

    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String EXCHANGE_NAME = "kutuphane.borrowing.exchange";
    public static final String ROUTING_KEY_BORROWED = "borrowing.borrowed";
    public static final String ROUTING_KEY_RETURNED = "borrowing.returned";
    public static final String ROUTING_KEY_OVERDUE = "borrowing.overdue";
    public static final String ROUTING_KEY_AVAILABLE = "borrowing.available";

    private final RabbitTemplate rabbitTemplate;

    public void publishBookBorrowed(Borrowing borrowing) {
        publish(BorrowingEventType.BOOK_BORROWED, ROUTING_KEY_BORROWED, borrowing);
    }

    public void publishBookReturned(Borrowing borrowing) {
        publish(BorrowingEventType.BOOK_RETURNED, ROUTING_KEY_RETURNED, borrowing);
    }

    public void publishBookOverdue(Borrowing borrowing) {
        publish(BorrowingEventType.BOOK_OVERDUE, ROUTING_KEY_OVERDUE, borrowing);
    }

    public void publishBookAvailable(Reservation reservation) {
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
                CURRENT_SCHEMA_VERSION
        );
        sendEvent(event, ROUTING_KEY_AVAILABLE);
    }

    private void publish(BorrowingEventType eventType, String routingKey, Borrowing borrowing) {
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
                CURRENT_SCHEMA_VERSION
        );
        sendEvent(event, routingKey);
    }

    public void sendEventOrThrow(BorrowingEvent event, String routingKey) {
        rabbitTemplate.convertAndSend(EXCHANGE_NAME, routingKey, event);
        log.info("RabbitMQ olayı yayınlandı: type={}, eventId={}, recordId={}, routingKey={}",
                event.eventType(), event.eventId(), event.borrowingId(), routingKey);
    }

    private void sendEvent(BorrowingEvent event, String routingKey) {
        try {
            sendEventOrThrow(event, routingKey);
        } catch (Exception ex) {
            log.warn("RabbitMQ olayı gönderilemedi (servis akışı etkilenmedi): type={}, eventId={}, recordId={}, sebep={}",
                    event.eventType(), event.eventId(), event.borrowingId(), ex.getMessage());
        }
    }
}
