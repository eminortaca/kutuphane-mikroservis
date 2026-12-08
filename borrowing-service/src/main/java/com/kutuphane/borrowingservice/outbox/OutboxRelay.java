package com.kutuphane.borrowingservice.outbox;

import com.kutuphane.borrowingservice.config.CorrelationIdFilter;
import com.kutuphane.borrowingservice.event.BorrowingEvent;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;

// outbox_events tablosunda bekleyen olayları RabbitMQ'ya teslim eder.
// Commit sonrası anlık gönderim başarısız olsa bile arka plan zamanlayıcısı üstel bekleme ile tekrar dener.
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private static final long MAX_BACKOFF_SECONDS = 300L;
    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboxEventRepository outboxEventRepository;
    private final BorrowingEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    @Value("${borrowing.outbox.max-retries:10}")
    private int maxRetries = 10;

    @Value("${borrowing.outbox.initial-backoff-seconds:5}")
    private long initialBackoffSeconds = 5;

    @Value("${borrowing.outbox.scheduler-enabled:true}")
    private boolean schedulerEnabled = true;

    // DB commit edildikten hemen sonra gecikmesiz teslimat dener; hata olursa ana akışı düşürmez.
    public void tryRelayNow(Long outboxEventId) {
        if (outboxEventId == null) {
            return;
        }
        try {
            processOutboxEvent(outboxEventId);
        } catch (Exception ex) {
            log.warn("Outbox anlık teslimatı sırasında beklenmeyen hata (arka planda tekrar denenecek): id={}, sebep={}",
                    outboxEventId, ex.getMessage());
        }
    }

    public void tryRelayAllNow(List<Long> outboxEventIds) {
        if (outboxEventIds == null || outboxEventIds.isEmpty()) {
            return;
        }
        for (Long id : outboxEventIds) {
            tryRelayNow(id);
        }
    }

    @Scheduled(fixedDelayString = "${borrowing.outbox.poll-interval-ms:5000}")
    public void pollPendingEvents() {
        if (!schedulerEnabled) {
            return;
        }
        relayPendingEvents();
    }

    public int relayPendingEvents() {
        List<OutboxEvent> pending = outboxEventRepository
                .findTop50ByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                        OutboxEventStatus.PENDING, LocalDateTime.now());
        int sentCount = 0;
        for (OutboxEvent event : pending) {
            try {
                if (processOutboxEvent(event.getId())) {
                    sentCount++;
                }
            } catch (Exception ex) {
                log.warn("Outbox olayı işlenemedi: id={}, eventId={}, sebep={}",
                        event.getId(), event.getEventId(), ex.getMessage());
            }
        }
        return sentCount;
    }

    boolean processOutboxEvent(Long id) {
        Boolean sent = transactionTemplate.execute(status -> {
            OutboxEvent outbox = outboxEventRepository.findById(id).orElse(null);
            if (outbox == null || outbox.getStatus() != OutboxEventStatus.PENDING) {
                return false;
            }

            BorrowingEvent event = objectMapper.readValue(outbox.getPayload(), BorrowingEvent.class);
            String correlationId = event.correlationId();
            boolean hasCid = correlationId != null && !correlationId.isBlank();
            if (hasCid) {
                MDC.put(CorrelationIdFilter.MDC_KEY, correlationId);
            }
            try {
                eventPublisher.sendEventOrThrow(event, outbox.getRoutingKey());
                outbox.setStatus(OutboxEventStatus.SENT);
                outbox.setSentAt(LocalDateTime.now());
                outbox.setLastError(null);
                outboxEventRepository.save(outbox);
                return true;
            } catch (Exception ex) {
                int nextRetry = outbox.getRetryCount() + 1;
                outbox.setRetryCount(nextRetry);
                outbox.setLastError(truncateError(ex.getMessage()));

                if (nextRetry >= maxRetries) {
                    outbox.setStatus(OutboxEventStatus.FAILED);
                    log.error("Outbox olayı maksimum deneme sayısına ({}) ulaştı ve FAILED işaretlendi: id={}, eventId={}",
                            maxRetries, outbox.getId(), outbox.getEventId(), ex);
                } else {
                    long backoffSeconds = Math.min(
                            MAX_BACKOFF_SECONDS,
                            initialBackoffSeconds * (1L << Math.min(nextRetry - 1, 10))
                    );
                    outbox.setStatus(OutboxEventStatus.PENDING);
                    outbox.setNextAttemptAt(LocalDateTime.now().plusSeconds(backoffSeconds));
                    log.warn("Outbox olayı gönderilemedi, {} sn sonra tekrar denenecek (deneme {}/{}): eventId={}, sebep={}",
                            backoffSeconds, nextRetry, maxRetries, outbox.getEventId(), ex.getMessage());
                }
                outboxEventRepository.save(outbox);
                return false;
            } finally {
                if (hasCid) {
                    MDC.remove(CorrelationIdFilter.MDC_KEY);
                }
            }
        });
        return Boolean.TRUE.equals(sent);
    }

    private String truncateError(String message) {
        if (message == null || message.isBlank()) {
            return "Bilinmeyen gönderim hatası";
        }
        return message.length() <= MAX_ERROR_LENGTH
                ? message
                : message.substring(0, MAX_ERROR_LENGTH);
    }
}
