package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import com.kutuphane.borrowingservice.exception.BorrowingFailedException;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import com.kutuphane.borrowingservice.repository.ReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BorrowingSagaRollbackTest {

    @Autowired
    private BorrowingService borrowingService;

    @Autowired
    private BorrowingRepository borrowingRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @MockitoBean
    private BookClient bookClient;

    @MockitoBean
    private MemberClient memberClient;

    @MockitoBean
    private BorrowingEventPublisher eventPublisher;

    @MockitoSpyBean
    private ReservationService reservationService;

    @BeforeEach
    void setUp() {
        borrowingRepository.deleteAll();
        reservationRepository.deleteAll();
    }

    @Test
    void borrowBook_whenReservationFulfillmentFails_shouldRollbackBorrowingAndCompensateStock() {
        when(memberClient.getMemberById(1L))
                .thenReturn(new MemberDto(1L, "Ahmet Yılmaz", "ahmet@example.com", "0555", "ACTIVE"));
        when(bookClient.decreaseStock(10L))
                .thenReturn(new BookDto(10L, "Suç ve Ceza", "Dostoyevski", 2));
        doThrow(new RuntimeException("Rezervasyon hatası"))
                .when(reservationService).markReservationFulfilledIfPresent(1L, 10L);

        assertThrows(BorrowingFailedException.class,
                () -> borrowingService.borrowBook(10L, 1L, null, null));

        // Yerel DB transaction rollback edilmeli -> H2 veritabanında hayalet ödünç kaydı kalmamalı
        assertEquals(0L, borrowingRepository.count());
        verify(bookClient).increaseStock(10L);
        verify(eventPublisher, never()).publishBookBorrowed(any());
    }

    @Test
    void returnBook_whenNotifyingNextMemberFails_shouldRollbackReturnAndCompensateStock() {
        Borrowing existing = new Borrowing();
        existing.setBookId(10L);
        existing.setBookTitle("Suç ve Ceza");
        existing.setMemberId(1L);
        existing.setBorrowerName("Ahmet Yılmaz");
        existing.setBorrowDate(LocalDate.now().minusDays(3));
        existing.setDueDate(LocalDate.now().plusDays(11));
        existing.setRenewCount(0);
        existing.setLateFee(0.0);
        existing.setStatus(BorrowingStatus.BORROWED);
        Borrowing saved = borrowingRepository.save(existing);

        doThrow(new RuntimeException("Rezervasyon bildirim hatası"))
                .when(reservationService).markNextWaitingMemberNotified(10L);

        assertThrows(BorrowingFailedException.class,
                () -> borrowingService.returnBook(saved.getId()));

        // Yerel DB transaction rollback edilmeli -> kayıt hâlâ BORROWED ve returnDate == null kalmalı
        Borrowing afterFailure = borrowingRepository.findById(saved.getId()).orElseThrow();
        assertEquals(BorrowingStatus.BORROWED, afterFailure.getStatus());
        assertNull(afterFailure.getReturnDate());
        verify(bookClient).increaseStock(10L);
        verify(bookClient).decreaseStock(10L);
        verify(eventPublisher, never()).publishBookReturned(any());
        verify(eventPublisher, never()).publishBookAvailable(any());
    }
}
