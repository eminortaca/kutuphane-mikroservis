package com.kutuphane.notificationservice.event;

import com.kutuphane.notificationservice.config.CorrelationIdFilter;
import com.kutuphane.notificationservice.config.RabbitMqConfig;
import com.kutuphane.notificationservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// RabbitMQ kuyruğuna düşen ödünç olaylarını asenkron olarak dinler.
// Olay içindeki correlationId'yi MDC'ye koyduğu için log takibi asenkron tarafta da devam eder.
@Slf4j
@Component
@RequiredArgsConstructor
public class BorrowingEventListener {

    private final NotificationService notificationService;

    @RabbitListener(queues = RabbitMqConfig.NOTIFICATION_QUEUE)
    public void handleBorrowingEvent(BorrowingEvent event) {
        if (event == null) {
            return;
        }

        if (event.correlationId() != null && !event.correlationId().isBlank()) {
            MDC.put(CorrelationIdFilter.MDC_KEY, event.correlationId());
        }
        try {
            log.info("RabbitMQ olayı alındı: type={}, borrowingId={}, memberId={}",
                    event.eventType(), event.borrowingId(), event.memberId());
            notificationService.createFromEvent(event);
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }
    }
}
