package com.kutuphane.borrowingservice.dto;

// Üye silinmeden önce aktif ödünç ve ödenmemiş gecikme cezası durumunu bildirir.
public record MemberBorrowingStatusDto(
        boolean hasActiveBorrowings,
        boolean hasUnpaidLateFees
) {
}
