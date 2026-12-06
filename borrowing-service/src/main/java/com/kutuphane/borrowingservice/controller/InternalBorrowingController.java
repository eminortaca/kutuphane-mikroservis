package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.dto.MemberBorrowingStatusDto;
import com.kutuphane.borrowingservice.exception.InternalAccessDeniedException;
import com.kutuphane.borrowingservice.service.BorrowingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

// Servisler arası (internal) uç nokta: yalnızca Member-Service üye silmeden önce kontrol için çağırır.
@RestController
@RequestMapping("/internal/borrowings")
public class InternalBorrowingController {

    private final BorrowingService borrowingService;
    private final String internalSecret;

    public InternalBorrowingController(
            BorrowingService borrowingService,
            @Value("${internal.api.secret}") String internalSecret) {
        this.borrowingService = borrowingService;
        this.internalSecret = internalSecret;
    }

    @GetMapping("/member/{memberId}/has-active")
    public MemberBorrowingStatusDto getMemberBorrowingStatus(
            @PathVariable Long memberId,
            @RequestHeader(value = "X-Internal-Secret", required = false) String secret) {
        validateInternalSecret(secret);
        return borrowingService.getMemberBorrowingStatus(memberId);
    }

    private void validateInternalSecret(String secret) {
        if (secret == null || !MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8),
                internalSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new InternalAccessDeniedException("Bu iç uç noktaya erişim yetkiniz yok!");
        }
    }
}
