package com.kutuphane.notificationservice.exception;

public class NotificationNotFoundException extends RuntimeException {
    public NotificationNotFoundException(Long id) {
        super("Bildirim bulunamadı! ID: " + id);
    }
}
