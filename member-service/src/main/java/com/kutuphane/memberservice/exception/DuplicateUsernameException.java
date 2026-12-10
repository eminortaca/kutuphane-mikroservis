package com.kutuphane.memberservice.exception;

// Aynı kullanıcı adı zaten kayıtlıysa fırlatılır -> HTTP 409 (Conflict)
public class DuplicateUsernameException extends RuntimeException {
    public DuplicateUsernameException(String username) {
        super("Bu kullanıcı adı zaten kullanılıyor: " + username);
    }
}
