package com.kutuphane.notificationservice.service;

import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.event.BorrowingEvent;
import com.kutuphane.notificationservice.exception.NotificationAccessDeniedException;
import com.kutuphane.notificationservice.exception.NotificationNotFoundException;
import com.kutuphane.notificationservice.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

// RabbitMQ'dan gelen ödünç olaylarını anlamlı bildirim kayıtlarına dönüştürür ve yönetir.
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;

    public Notification createFromEvent(BorrowingEvent event) {
        Notification notification = new Notification();
        notification.setMemberId(event.memberId());
        notification.setRecipientName(event.borrowerName());
        notification.setBorrowingId(event.borrowingId());
        notification.setBookTitle(event.bookTitle());
        notification.setType(event.eventType());
        notification.setMessage(buildMessage(event));
        notification.setRead(false);
        notification.setCreatedAt(event.occurredAt() != null ? event.occurredAt() : LocalDateTime.now());
        notification.setCorrelationId(event.correlationId());

        Notification saved = notificationRepository.save(notification);
        log.info("Bildirim oluşturuldu: id={}, type={}, memberId={}, mesaj='{}'",
                saved.getId(), saved.getType(), saved.getMemberId(), saved.getMessage());
        return saved;
    }

    public List<Notification> getNotifications(Long memberId, boolean unreadOnly) {
        if (memberId != null && unreadOnly) {
            return notificationRepository.findByMemberIdAndReadFalseOrderByCreatedAtDesc(memberId);
        }
        if (memberId != null) {
            return notificationRepository.findByMemberIdOrderByCreatedAtDesc(memberId);
        }
        if (unreadOnly) {
            return notificationRepository.findByReadFalseOrderByCreatedAtDesc();
        }
        return notificationRepository.findAllByOrderByCreatedAtDesc();
    }

    public Notification markAsRead(Long id) {
        return markAsRead(id, null, null);
    }

    public Notification markAsRead(Long id, String authRole, Long authMemberId) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException(id));

        if ("MEMBER".equalsIgnoreCase(authRole)
                && (authMemberId == null || !authMemberId.equals(notification.getMemberId()))) {
            throw new NotificationAccessDeniedException("Bu bildirimi güncelleme yetkiniz yok!");
        }

        if (!notification.isRead()) {
            notification.setRead(true);
            notification = notificationRepository.save(notification);
        }
        return notification;
    }

    private String buildMessage(BorrowingEvent event) {
        String member = event.borrowerName() != null ? event.borrowerName() : "Sayın Üye";
        String book = event.bookTitle() != null ? event.bookTitle() : "Kitap";
        NotificationType type = event.eventType();

        if (type == NotificationType.BOOK_BORROWED) {
            return String.format("%s, '%s' kitabını ödünç aldınız. Son teslim tarihi: %s.",
                    member, book, event.dueDate());
        }
        if (type == NotificationType.BOOK_RETURNED) {
            double fee = event.lateFee() != null ? event.lateFee() : 0.0;
            if (fee > 0) {
                return String.format("%s, '%s' kitabı iade edildi. Gecikme ücreti: %.2f TL.",
                        member, book, fee);
            }
            return String.format("%s, '%s' kitabı zamanında iade edildi. Teşekkürler.", member, book);
        }
        if (type == NotificationType.BOOK_OVERDUE) {
            double fee = event.lateFee() != null ? event.lateFee() : 0.0;
            return String.format("%s, '%s' kitabının teslim süresi geçti (Son teslim: %s, güncel ceza: %.2f TL).",
                    member, book, event.dueDate(), fee);
        }
        if (type == NotificationType.BOOK_AVAILABLE) {
            return String.format("%s, rezerve ettiğiniz '%s' kitabı iade edildi ve artık ödünç almaya hazır!",
                    member, book);
        }
        return String.format("%s için '%s' hakkında yeni kütüphane bildirimi.", member, book);
    }
}
