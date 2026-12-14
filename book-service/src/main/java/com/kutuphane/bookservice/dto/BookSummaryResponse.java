package com.kutuphane.bookservice.dto;

// Kütüphane kitap envanteri özetini istemciye dönen yanıt DTO'su.
public record BookSummaryResponse(
        long totalBooks,
        long totalCopies,
        long availableCopies,
        long borrowedCopies
) {
}
