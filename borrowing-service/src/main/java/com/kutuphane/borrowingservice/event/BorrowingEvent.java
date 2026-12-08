package com.kutuphane.borrowingservice.event;

import java.time.LocalDate;
import java.time.LocalDateTime;

// RabbitMQ'ya JSON olarak gönderilen standart ödünç olayı (Event)
public record BorrowingEvent(
        BorrowingEventType eventType,
        Long borrowingId,
        Long bookId,
        String bookTitle,
        Long memberId,
        String borrowerName,
        LocalDate dueDate,
        Double lateFee,
        LocalDateTime occurredAt,
        String correlationId,
        String eventId,
        int schemaVersion
) {
    // Geriye dönük uyumluluk için eventId ve schemaVersion olmadan çağrılabilen delegasyon kurucusu
    public BorrowingEvent(
            BorrowingEventType eventType,
            Long borrowingId,
            Long bookId,
            String bookTitle,
            Long memberId,
            String borrowerName,
            LocalDate dueDate,
            Double lateFee,
            LocalDateTime occurredAt,
            String correlationId
    ) {
        this(eventType, borrowingId, bookId, bookTitle, memberId, borrowerName,
                dueDate, lateFee, occurredAt, correlationId, null, 1);
    }
}
