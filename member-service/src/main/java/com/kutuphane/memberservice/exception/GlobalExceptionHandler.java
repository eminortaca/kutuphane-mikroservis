package com.kutuphane.memberservice.exception;

import com.kutuphane.memberservice.config.CorrelationIdFilter;
import org.slf4j.MDC;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.stream.Collectors;

// Member-Service'teki tüm hataları yakalayıp standart JSON ve doğru HTTP koduna çevirir.
@RestControllerAdvice
public class GlobalExceptionHandler {

    // Üye yok -> 404
    @ExceptionHandler(MemberNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleMemberNotFound(MemberNotFoundException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    // E-posta zaten kayıtlı -> 409
    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateEmail(DuplicateEmailException ex) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Kullanıcı adı zaten kayıtlı -> 409
    @ExceptionHandler(DuplicateUsernameException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateUsername(DuplicateUsernameException ex) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Kullanıcı adı veya şifre hatalı -> 401
    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(InvalidCredentialsException ex) {
        return buildResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    // İç servis gizli anahtarı eksik/hatalı -> 403
    @ExceptionHandler(InternalAccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleInternalAccessDenied(InternalAccessDeniedException ex) {
        return buildResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    // Üyenin aktif ödüncü veya ödenmemiş cezası varsa silinemez -> 409
    @ExceptionHandler(MemberInUseException.class)
    public ResponseEntity<ErrorResponse> handleMemberInUse(MemberInUseException ex) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Borrowing-Service'e ulaşılamıyor -> 503
    @ExceptionHandler(BorrowingServiceUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleBorrowingServiceUnavailable(BorrowingServiceUnavailableException ex) {
        return buildResponse(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    // Girdi doğrulama hatası (@Valid) -> 400
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(DefaultMessageSourceResolvable::getDefaultMessage)
                .collect(Collectors.joining(", "));
        return buildResponse(HttpStatus.BAD_REQUEST, message);
    }

    // Zorunlu parametre eksik gönderilirse -> 400
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Eksik parametre: " + ex.getParameterName());
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        ErrorResponse body = new ErrorResponse(
                status.value(), status.getReasonPhrase(), message, LocalDateTime.now(), correlationId);
        return ResponseEntity.status(status).body(body);
    }
}
