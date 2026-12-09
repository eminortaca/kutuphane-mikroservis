package com.kutuphane.notificationservice.controller;

import com.kutuphane.notificationservice.config.GatewaySecretFilter;
import com.kutuphane.notificationservice.entity.Notification;
import com.kutuphane.notificationservice.entity.NotificationType;
import com.kutuphane.notificationservice.exception.NotificationAccessDeniedException;
import com.kutuphane.notificationservice.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(NotificationController.class)
class NotificationControllerTest {

    private static final String GATEWAY_SECRET = "test-gateway-secret";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    void getNotifications_shouldReturnListWithPaginationHeaders() throws Exception {
        Notification item = new Notification(1L, 1L, "Ahmet Yılmaz", 10L, "1984",
                NotificationType.BOOK_BORROWED, "Ödünç alındı", false, LocalDateTime.now(), "cid-1");
        when(notificationService.getNotifications(1L, false, 0, 20))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/notifications")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("memberId", "1"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(header().string("X-Total-Pages", "1"))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].type").value("BOOK_BORROWED"))
                .andExpect(jsonPath("$[0].read").value(false));
    }

    @Test
    void markAsRead_whenMemberTriesAnotherMembersNotification_shouldReturn403() throws Exception {
        when(notificationService.markAsRead(1L, "MEMBER", 2L))
                .thenThrow(new NotificationAccessDeniedException("Bu bildirimi güncelleme yetkiniz yok!"));

        mockMvc.perform(put("/api/notifications/1/read")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .header("X-Auth-Role", "MEMBER")
                        .header("X-Auth-Member-Id", "2")
                        .header("X-Correlation-Id", "cid-notification-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.correlationId").value("cid-notification-403"));
    }
}
