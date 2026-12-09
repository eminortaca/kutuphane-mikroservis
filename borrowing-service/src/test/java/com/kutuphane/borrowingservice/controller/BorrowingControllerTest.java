package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.config.GatewaySecretFilter;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.exception.BookAlreadyReturnedException;
import com.kutuphane.borrowingservice.exception.BookServiceUnavailableException;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.exception.BorrowingRuleViolationException;
import com.kutuphane.borrowingservice.service.BorrowingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BorrowingController.class)
class BorrowingControllerTest {

    private static final String GATEWAY_SECRET = "test-gateway-secret";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BorrowingService borrowingService;

    @Test
    void borrowBook_whenValid_shouldReturn201() throws Exception {
        Borrowing saved = new Borrowing(1L, 10L, "Suç ve Ceza", 1L, "Ahmet Yılmaz",
                LocalDate.now(), LocalDate.now().plusDays(14), null, 0, 0.0, BorrowingStatus.BORROWED);
        when(borrowingService.borrowBook(10L, 1L, null, null, null)).thenReturn(saved);

        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/borrowings/1")))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.status").value("BORROWED"));
    }

    @Test
    void borrowBook_whenDurationDaysOutOfRange_shouldReturn400() throws Exception {
        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1")
                        .param("durationDays", "3650"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1")
                        .param("durationDays", "-5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void borrowBook_whenMemberProvidesDurationDays_shouldReturn403() throws Exception {
        when(borrowingService.borrowBook(10L, 1L, null, 30, "MEMBER"))
                .thenThrow(new BorrowingAccessDeniedException(
                        "Ödünç süresini (durationDays) yalnızca ADMIN veya LIBRARIAN değiştirebilir!"));

        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .header("X-Auth-Role", "MEMBER")
                        .param("bookId", "10")
                        .param("memberId", "1")
                        .param("durationDays", "30"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void borrowBook_whenRuleViolated_shouldReturn409() throws Exception {
        when(borrowingService.borrowBook(10L, 1L, null, null, null))
                .thenThrow(new BorrowingRuleViolationException("Bir üye aynı anda en fazla 3 kitap ödünç alabilir!"));

        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void borrowBook_whenBookServiceDown_shouldReturn503() throws Exception {
        when(borrowingService.borrowBook(10L, 1L, null, null, null))
                .thenThrow(new BookServiceUnavailableException("Kitap servisine şu an ulaşılamıyor"));

        mockMvc.perform(post("/api/borrowings")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .param("bookId", "10")
                        .param("memberId", "1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));
    }

    @Test
    void returnBook_whenAlreadyReturned_shouldReturn409() throws Exception {
        when(borrowingService.returnBook(1L, null, null)).thenThrow(new BookAlreadyReturnedException(1L));

        mockMvc.perform(put("/api/borrowings/1/return")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Bu kitap zaten iade edilmiş! Ödünç ID: 1"));
    }

    @Test
    void returnBook_whenMemberTriesAnotherMembersBorrowing_shouldReturn403() throws Exception {
        when(borrowingService.returnBook(1L, "MEMBER", 2L))
                .thenThrow(new BorrowingAccessDeniedException("Bu ödünç kaydına erişim yetkiniz yok!"));

        mockMvc.perform(put("/api/borrowings/1/return")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .header("X-Auth-Role", "MEMBER")
                        .header("X-Auth-Member-Id", "2")
                        .header("X-Correlation-Id", "cid-borrowing-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Bu ödünç kaydına erişim yetkiniz yok!"))
                .andExpect(jsonPath("$.correlationId").value("cid-borrowing-403"));
    }

    @Test
    void renewBorrowing_whenOptimisticLockConflict_shouldReturn409() throws Exception {
        when(borrowingService.renewBorrowing(1L, null, null))
                .thenThrow(new ObjectOptimisticLockingFailureException(Borrowing.class, 1L));

        mockMvc.perform(put("/api/borrowings/1/renew")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void payLateFee_whenStaff_shouldReturn200WithLateFeePaidTrue() throws Exception {
        Borrowing paid = new Borrowing(1L, 10L, "Suç ve Ceza", 1L, "Ahmet Yılmaz",
                LocalDate.now().minusDays(20), LocalDate.now().minusDays(6), LocalDate.now(),
                0, 30.0, BorrowingStatus.RETURNED);
        paid.setLateFeePaid(true);
        when(borrowingService.payLateFee(1L, "LIBRARIAN")).thenReturn(paid);

        mockMvc.perform(put("/api/borrowings/1/pay-fee")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET)
                        .header("X-Auth-Role", "LIBRARIAN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.lateFee").value(30.0))
                .andExpect(jsonPath("$.lateFeePaid").value(true));
    }

    @Test
    void getAllBorrowings_shouldReturn200AndPaginationHeaders() throws Exception {
        Borrowing item = new Borrowing(1L, 10L, "Suç ve Ceza", 1L, "Ahmet Yılmaz",
                LocalDate.now(), LocalDate.now().plusDays(14), null, 0, 0.0, BorrowingStatus.BORROWED);
        when(borrowingService.getAllBorrowings(null, 1L, 0, 10))
                .thenReturn(new PageImpl<>(List.of(item), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/borrowings")
                        .param("memberId", "1")
                        .param("page", "0")
                        .param("size", "10")
                        .header(GatewaySecretFilter.GATEWAY_SECRET_HEADER, GATEWAY_SECRET))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(header().string("X-Total-Pages", "1"))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].bookTitle").value("Suç ve Ceza"));
    }
}
