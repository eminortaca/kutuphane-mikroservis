package com.kutuphane.memberservice.exception;

// Kullanıcı adı veya şifre hatalı olduğunda fırlatılır -> HTTP 401 (Unauthorized)
public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException(String message) {
        super(message);
    }
}
