package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.config.GatewaySecretFilter;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.service.ReservationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ReservationController.class)
class ReservationControllerTest {

    private static final String GATEWAY_SECRET = "test-gateway-secret";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReservationService reservationService;

    @Test
    void createReservation_whenValid_shouldReturn201() throws Exception {
        Reservation saved = new Reservation(7L, 10L, "1984", 1L, "Ahmet Yılmaz",
                ReservationStatus.WAITING, LocalDateTime.now(), null);
        when(reservationService.createReservation(10L, 1L)).thenReturn(saved);

        mockMvc.perform(post("/api/reservations")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/reservations/7")))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("WAITING"));
    }

    @Test
    void cancelReservation_whenDifferentMember_shouldReturn403() throws Exception {
        when(reservationService.cancelReservation(7L, "MEMBER", 2L))
                .thenThrow(new BorrowingAccessDeniedException("Bu rezervasyonu iptal etme yetkiniz yok!"));

        mockMvc.perform(put("/api/reservations/7/cancel")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .header("X-Auth-Role", "MEMBER")
                        .header("X-Auth-Member-Id", "2")
                        .header("X-Correlation-Id", "cid-reservation-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.correlationId").value("cid-reservation-403"));
    }

    @Test
    void getReservations_shouldReturn200AndPaginationHeaders() throws Exception {
        Reservation item = new Reservation(7L, 10L, "1984", 1L, "Ahmet Yılmaz",
                ReservationStatus.WAITING, LocalDateTime.now(), null);
        when(reservationService.getReservations(null, 1L, null, 0, 10))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/reservations")
                        .param("memberId", "1")
                        .param("page", "0")
                        .param("size", "10")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(header().string("X-Total-Pages", "1"))
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].bookTitle").value("1984"));
    }
}
