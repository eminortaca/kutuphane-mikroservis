package com.kutuphane.borrowingservice.outbox;

// Outbox tablosundaki olayların RabbitMQ'ya teslim durumu
public enum OutboxEventStatus {
    PENDING, // RabbitMQ'ya gönderilmeyi bekliyor
    SENT,    // Başarıyla RabbitMQ'ya yayınlandı
    FAILED   // Maksimum yeniden deneme sayısı aşıldı, inceleme bekliyor
}
