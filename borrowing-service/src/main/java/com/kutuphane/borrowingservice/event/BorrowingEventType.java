package com.kutuphane.borrowingservice.event;

// Ödünç yaşam döngüsünde RabbitMQ üzerinden yayınlanan olay türleri
public enum BorrowingEventType {
    BOOK_BORROWED,
    BOOK_RETURNED,
    BOOK_OVERDUE,
    BOOK_AVAILABLE
}
