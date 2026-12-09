package com.kutuphane.notificationservice.controller;

import com.kutuphane.notificationservice.dto.NotificationResponse;
import com.kutuphane.notificationservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    // 1. Bildirimleri sayfalı listele (opsiyonel memberId ve unreadOnly filtreleriyle)
    @GetMapping
    public ResponseEntity<List<NotificationResponse>> getNotifications(
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false, defaultValue = "false") boolean unreadOnly,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        Page<NotificationResponse> result = notificationService
                .getNotifications(memberId, unreadOnly, page, size)
                .map(NotificationResponse::from);
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Total-Pages", String.valueOf(result.getTotalPages()))
                .body(result.getContent());
    }

    // 2. Bildirimi okundu olarak işaretle
    @PutMapping("/{id}/read")
    public NotificationResponse markAsRead(
            @PathVariable Long id,
            @RequestHeader(value = "X-Auth-Role", required = false) String authRole,
            @RequestHeader(value = "X-Auth-Member-Id", required = false) Long authMemberId) {
        return NotificationResponse.from(notificationService.markAsRead(id, authRole, authMemberId));
    }
}
