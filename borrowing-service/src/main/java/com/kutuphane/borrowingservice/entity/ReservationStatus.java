package com.kutuphane.borrowingservice.entity;

// Kitap rezervasyonunun yaşam döngüsü durumları
public enum ReservationStatus {
    WAITING,    // Stok yokken sırada bekliyor
    NOTIFIED,   // Kitap iade edildi, sıradaki bu üyeye müsaitlik bildirimi gönderildi
    FULFILLED,  // Üye kitabı ödünç aldı
    CANCELLED,  // Rezervasyon iptal edildi
    EXPIRED     // Bildirim sonrası tanınan sürede kitap ödünç alınmadığı için süresi doldu
}
