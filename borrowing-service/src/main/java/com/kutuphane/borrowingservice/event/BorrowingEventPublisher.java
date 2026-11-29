package com.kutuphane.borrowingservice.event;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.entity.Borrowing;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

// Ödünç alma, iade ve gecikme olaylarını RabbitMQ exchange'ine yayınlar.
// RabbitMQ erişilemez durumda olsa bile ana iş akışını bozmaz; yalnızca uyarı logu yazar.
@Slf4j
@Component
@RequiredArgsConstructor
public class BorrowingEventPublisher {

    public static final String EXCHANGE_NAME = "kutuphane.borrowing.exchange";
    public static final String ROUTING_KEY_BORROWED = "borrowing.borrowed";
    public static final String ROUTING_KEY_RETURNED = "borrowing.returned";
    public static final String ROUTING_KEY_OVERDUE = "borrowing.overdue";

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
                correlationId
        );

        try {
            rabbitTemplate.convertAndSend(EXCHANGE_NAME, routingKey, event);
            log.info("RabbitMQ olayı yayınlandı: type={}, borrowingId={}, routingKey={}",
                    eventType, borrowing.getId(), routingKey);
        } catch (Exception ex) {
            log.warn("RabbitMQ olayı gönderilemedi (servis akışı etkilenmedi): type={}, borrowingId={}, sebep={}",
                    eventType, borrowing.getId(), ex.getMessage());
        }
    }
}
