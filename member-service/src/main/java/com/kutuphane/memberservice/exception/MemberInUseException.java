package com.kutuphane.memberservice.exception;

// Aktif ödünç kaydı veya ödenmemiş gecikme cezası olan üye silinmek istendiğinde fırlatılır -> HTTP 409 (Conflict)
public class MemberInUseException extends RuntimeException {
    public MemberInUseException(String message) {
        super(message);
    }
}
