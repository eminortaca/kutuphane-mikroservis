package com.kutuphane.borrowingservice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "reservations")
@Getter
@Setter
@NoArgsConstructor
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long bookId;
    private String bookTitle;

    private Long memberId;
    private String memberName;

    @Enumerated(EnumType.STRING)
    private ReservationStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime notifiedAt;
    private LocalDateTime expiresAt; // Bildirilen üyenin kitabı ödünç alabileceği son zaman

    @Version
    private Long version; // Eşzamanlı iptal / süre aşımı çakışmalarını önler

    public Reservation(Long id, Long bookId, String bookTitle, Long memberId, String memberName,
                       ReservationStatus status, LocalDateTime createdAt, LocalDateTime notifiedAt) {
        this.id = id;
        this.bookId = bookId;
        this.bookTitle = bookTitle;
        this.memberId = memberId;
        this.memberName = memberName;
        this.status = status;
        this.createdAt = createdAt;
        this.notifiedAt = notifiedAt;
    }
}
