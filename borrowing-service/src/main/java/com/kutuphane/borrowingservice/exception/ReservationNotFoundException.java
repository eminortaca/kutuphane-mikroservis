package com.kutuphane.borrowingservice.exception;

public class ReservationNotFoundException extends RuntimeException {
    public ReservationNotFoundException(Long id) {
        super("Rezervasyon kaydı bulunamadı! ID: " + id);
    }
}
