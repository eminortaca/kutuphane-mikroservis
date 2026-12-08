package com.kutuphane.borrowingservice.controller;

import com.kutuphane.borrowingservice.dto.MemberBorrowingStatusDto;
import com.kutuphane.borrowingservice.service.BorrowingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalBorrowingController.class)
class InternalBorrowingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BorrowingService borrowingService;

    @Test
    void getMemberBorrowingStatus_withoutInternalSecret_shouldReturn403() throws Exception {
        mockMvc.perform(get("/internal/borrowings/member/1/has-active")
                        .header("X-Correlation-Id", "cid-internal-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.correlationId").value("cid-internal-403"));
    }

    @Test
    void getMemberBorrowingStatus_withValidInternalSecret_shouldReturn200() throws Exception {
        when(borrowingService.getMemberBorrowingStatus(1L))
                .thenReturn(new MemberBorrowingStatusDto(true, false));

        mockMvc.perform(get("/internal/borrowings/member/1/has-active")
                        .header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasActiveBorrowings").value(true))
                .andExpect(jsonPath("$.hasUnpaidLateFees").value(false));
    }
}
