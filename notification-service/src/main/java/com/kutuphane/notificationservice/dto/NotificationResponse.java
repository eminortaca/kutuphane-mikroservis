package com.kutuphane.notificationservice.dto;

import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;

import java.time.LocalDateTime;

// İstemciye dönen bildirim kaydı
public record NotificationResponse(
        Long id,
        Long memberId,
        String recipientName,
        Long borrowingId,
        String bookTitle,
        NotificationType type,
        String message,
        boolean read,
        LocalDateTime createdAt,
        String correlationId
) {
    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getMemberId(),
                notification.getRecipientName(),
                notification.getBorrowingId(),
                notification.getBookTitle(),
                notification.getType(),
                notification.getMessage(),
                notification.isRead(),
                notification.getCreatedAt(),
                notification.getCorrelationId()
        );
    }
}
