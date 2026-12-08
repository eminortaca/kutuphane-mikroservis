package com.kutuphane.notificationservice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@NoArgsConstructor
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long memberId;
    private String recipientName;
    private Long borrowingId;
    private String bookTitle;

    @Enumerated(EnumType.STRING)
    private NotificationType type;

    @Column(length = 500)
    private String message;

    // "read" bazı SQL lehçelerinde ayrılmış kelime olabildiği için sütun adını açıkça veriyoruz
    @Column(name = "is_read", nullable = false)
    private boolean read;

    private LocalDateTime createdAt;
    private String correlationId;

    // Aynı eventId'li olayın ikinci kez işlenmesini engellemek için tekil olay kimliği
    @Column(name = "event_id", length = 64, unique = true)
    private String eventId;

    public Notification(Long id, Long memberId, String recipientName, Long borrowingId, String bookTitle,
                        NotificationType type, String message, boolean read, LocalDateTime createdAt,
                        String correlationId) {
        this.id = id;
        this.memberId = memberId;
        this.recipientName = recipientName;
        this.borrowingId = borrowingId;
        this.bookTitle = bookTitle;
        this.type = type;
        this.message = message;
        this.read = read;
        this.createdAt = createdAt;
        this.correlationId = correlationId;
    }
}
