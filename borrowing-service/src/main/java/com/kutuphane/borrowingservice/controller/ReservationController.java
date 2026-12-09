package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.dto.ReservationResponse;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import com.kutuphane.borrowingservice.service.ReservationService;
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
@RequestMapping("/api/reservations")
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationService reservationService;

    // 1. Stoğu biten kitap için rezervasyon sırasına gir -> 201 Created
    @PostMapping
    public ResponseEntity<ReservationResponse> createReservation(
            @RequestParam @NotNull(message = "Kitap ID belirtilmelidir!") @Positive(message = "Kitap ID pozitif olmalıdır!") Long bookId,
            @RequestParam @NotNull(message = "Üye ID belirtilmelidir!") @Positive(message = "Üye ID pozitif olmalıdır!") Long memberId) {
        ReservationResponse created = ReservationResponse.from(
                reservationService.createReservation(bookId, memberId));
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    // 2. Rezervasyonları listele / filtrele / sayfala
    @GetMapping
    public ResponseEntity<List<ReservationResponse>> getReservations(
            @RequestParam(required = false) ReservationStatus status,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long bookId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        Page<ReservationResponse> result = reservationService.getReservations(status, memberId, bookId, page, size)
                .map(ReservationResponse::from);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(result.getTotalPages()))
                .body(result.getContent());
    }

    // 3. Rezervasyonu iptal et
    @PutMapping("/{id}/cancel")
    public ReservationResponse cancelReservation(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole,
            @RequestHeader(value = "X-Auth-Member-Id", required = false) Long authMemberId) {
        return ReservationResponse.from(reservationService.cancelReservation(id, authRole, authMemberId));
    }
}
