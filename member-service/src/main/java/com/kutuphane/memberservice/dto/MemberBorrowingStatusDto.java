package com.kutuphane.memberservice.dto;

// Borrowing-Service'ten dönen aktif ödünç ve ödenmemiş ceza özeti.
public record MemberBorrowingStatusDto(
        boolean hasActiveBorrowings,
        boolean hasUnpaidLateFees
) {
}
