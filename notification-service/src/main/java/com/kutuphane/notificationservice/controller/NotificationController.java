package com.kutuphane.notificationservice.controller;

import com.kutuphane.notificationservice.dto.NotificationResponse;
import com.kutuphane.notificationservice.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    // 1. Bildirimleri listele (opsiyonel memberId ve unreadOnly filtreleriyle)
    @GetMapping
    public List<NotificationResponse> getNotifications(
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false, defaultValue = "false") boolean unreadOnly) {
        return notificationService.getNotifications(memberId, unreadOnly).stream()
                .map(NotificationResponse::from)
                .toList();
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
