package com.kutuphane.memberservice.controller;

import com.kutuphane.memberservice.dto.AuthRegisterRequest;
import com.kutuphane.memberservice.dto.AuthUserDto;
import com.kutuphane.memberservice.dto.AuthVerifyRequest;
import com.kutuphane.memberservice.exception.InternalAccessDeniedException;
import com.kutuphane.memberservice.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// API Gateway'in kimlik doğrulama ve kayıt işlemleri için çağırdığı iç uç noktalar (X-Internal-Secret korumalı).
@RestController
@RequestMapping("/internal/auth")
public class InternalAuthController {

    private final AuthService authService;
    private final String internalSecret;

    public InternalAuthController(
            AuthService authService,
            @Value("${internal.api.secret}") String internalSecret) {
        this.authService = authService;
        this.internalSecret = internalSecret;
    }

    @PostMapping("/verify")
    public AuthUserDto verify(
            @Valid @RequestBody AuthVerifyRequest request,
            @RequestHeader(value = "X-Internal-Secret", required = false) String secret) {
        validateInternalSecret(secret);
        return authService.verifyCredentials(request.username(), request.password());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthUserDto> register(
            @Valid @RequestBody AuthRegisterRequest request,
            @RequestHeader(value = "X-Internal-Secret", required = false) String secret) {
        validateInternalSecret(secret);
        AuthUserDto created = authService.registerMemberUser(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    private void validateInternalSecret(String secret) {
        if (secret == null || !MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8),
                internalSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new InternalAccessDeniedException("Bu iç uç noktaya erişim yetkiniz yok!");
        }
    }
}
