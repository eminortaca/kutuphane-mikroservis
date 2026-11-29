package com.kutuphane.notificationservice.event;

import com.kutuphane.notificationservice.entity.NotificationType;

import java.time.LocalDate;
import java.time.LocalDateTime;

// borrowing-service tarafından RabbitMQ'ya bırakılan JSON olayının karşılığı
public record BorrowingEvent(
        NotificationType eventType,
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
