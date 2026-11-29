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
        String correlationId
) {
}
