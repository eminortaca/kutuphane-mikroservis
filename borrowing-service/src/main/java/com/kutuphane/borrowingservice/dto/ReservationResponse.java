package com.kutuphane.borrowingservice.dto;

import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;

import java.time.LocalDateTime;

public record ReservationResponse(
        Long id,
        Long bookId,
        String bookTitle,
        Long memberId,
        String memberName,
        ReservationStatus status,
        LocalDateTime createdAt,
        LocalDateTime notifiedAt,
        LocalDateTime expiresAt
) {
    public static ReservationResponse from(Reservation reservation) {
        return new ReservationResponse(
                reservation.getId(),
                reservation.getBookId(),
                reservation.getBookTitle(),
                reservation.getMemberId(),
                reservation.getMemberName(),
                reservation.getStatus(),
                reservation.getCreatedAt(),
                reservation.getNotifiedAt(),
                reservation.getExpiresAt()
        );
    }
}
