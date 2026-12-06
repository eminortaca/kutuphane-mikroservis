package com.kutuphane.memberservice.exception;

// Borrowing-Service çökmüş, yavaşlamış veya devre kesici açık olduğunda fırlatılır -> HTTP 503 (Service Unavailable)
public class BorrowingServiceUnavailableException extends RuntimeException {
    public BorrowingServiceUnavailableException(String message) {
        super(message);
    }
}
