package com.kutuphane.memberservice.client;

import com.kutuphane.memberservice.exception.BorrowingServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

// Borrowing-Service'e ulaşılamazsa üyenin yanlışlıkla silinmesini önlemek için 503 hatası fırlatır (fail-safe).
@Slf4j
@Component
public class BorrowingClientFallbackFactory implements FallbackFactory<BorrowingClient> {

    @Override
    public BorrowingClient create(Throwable cause) {
        return memberId -> {
            if (cause instanceof CallNotPermittedException) {
                log.warn("Devre kesici açık, Borrowing-Service çağrılmadı. memberId={}", memberId);
            } else {
                log.error("Borrowing-Service çağrısı başarısız. memberId={}, sebep={}", memberId, cause.toString());
            }
            throw new BorrowingServiceUnavailableException(
                    "Ödünç servisine şu an ulaşılamadığı için üye silme işlemi doğrulanamıyor. Lütfen daha sonra tekrar deneyin.");
        };
    }
}
