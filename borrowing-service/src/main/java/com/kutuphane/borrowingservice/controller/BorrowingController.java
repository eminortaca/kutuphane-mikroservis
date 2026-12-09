package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.dto.BorrowingResponse;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.service.BorrowingService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@Validated
@RestController
@RequestMapping("/api/borrowings")
@RequiredArgsConstructor
public class BorrowingController {

    private final BorrowingService borrowingService;

    // 1. Kitap ödünç al -> 201 Created + Location: /api/borrowings/{id}
    @PostMapping
    public ResponseEntity<BorrowingResponse> borrowBook(
            @RequestParam @NotNull(message = "Kitap ID belirtilmelidir!") @Positive(message = "Kitap ID pozitif bir sayı olmalıdır!") Long bookId,
            @RequestParam(required = false) @Positive(message = "Üye ID pozitif bir sayı olmalıdır!") Long memberId,
            @RequestParam(required = false) String borrowerName,
            @RequestParam(required = false)
            @Min(value = 1, message = "Ödünç süresi en az 1 gün olmalıdır!")
            @Max(value = 60, message = "Ödünç süresi en fazla 60 gün olabilir!") Integer durationDays,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole) {
        BorrowingResponse created = BorrowingResponse.from(
                borrowingService.borrowBook(bookId, memberId, borrowerName, durationDays, authRole));
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    // 2. Kitap iade et
    @PutMapping("/{id}/return")
    public BorrowingResponse returnBook(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole,
            @RequestHeader(value = "X-Auth-Member-Id", required = false) Long authMemberId) {
        return BorrowingResponse.from(borrowingService.returnBook(id, authRole, authMemberId));
    }

    // 3. Ödünç süresini uzat (max 1 kez)
    @PutMapping("/{id}/renew")
    public BorrowingResponse renewBorrowing(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole,
            @RequestHeader(value = "X-Auth-Member-Id", required = false) Long authMemberId) {
        return BorrowingResponse.from(borrowingService.renewBorrowing(id, authRole, authMemberId));
    }

    // 3.5 Gecikme cezasını ödendi olarak işaretle (yalnızca ADMIN veya LIBRARIAN)
    @PutMapping("/{id}/pay-fee")
    public BorrowingResponse payLateFee(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole) {
        return BorrowingResponse.from(borrowingService.payLateFee(id, authRole));
    }

    // 4. Ödünç kayıtlarını listele / filtrele / sayfala (?status=&memberId=&page=&size=)
    @GetMapping
    public ResponseEntity<List<BorrowingResponse>> getAllBorrowings(
            @RequestParam(required = false) BorrowingStatus status,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        Page<BorrowingResponse> result = borrowingService.getAllBorrowings(status, memberId, page, size)
                .map(BorrowingResponse::from);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(result.getTotalPages()))
                .body(result.getContent());
    }

    // 5. ID'ye göre ödünç kaydı getir
    @GetMapping("/{id}")
    public BorrowingResponse getBorrowingById(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole,
            @RequestHeader(value = "X-Auth-Member-Id", required = false) Long authMemberId) {
        return BorrowingResponse.from(borrowingService.getBorrowingById(id, authRole, authMemberId));
    }
}
