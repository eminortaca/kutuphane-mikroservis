package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.exception.BorrowingRuleViolationException;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import com.kutuphane.borrowingservice.repository.ReservationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private BorrowingRepository borrowingRepository;

    @Mock
    private BookClient bookClient;

    @Mock
    private MemberClient memberClient;

    @Mock
    private BorrowingEventPublisher eventPublisher;

    @InjectMocks
    private ReservationService reservationService;

    @Test
    void createReservation_whenBookOutOfStock_shouldSaveWaitingReservation() {
        when(memberClient.getMemberById(1L))
                .thenReturn(new MemberDto(1L, "Ahmet Yılmaz", "ahmet@kutuphane.com", "0555", "ACTIVE"));
        when(bookClient.getBookById(10L))
                .thenReturn(new BookDto(10L, "1984", "George Orwell", 0));
        when(borrowingRepository.existsByMemberIdAndBookIdAndStatusIn(eq(1L), eq(10L), anyCollection()))
                .thenReturn(false);
        when(reservationRepository.existsByMemberIdAndBookIdAndStatusIn(eq(1L), eq(10L), anyCollection()))
                .thenReturn(false);
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> {
            Reservation r = inv.getArgument(0);
            r.setId(5L);
            return r;
        });

        Reservation created = reservationService.createReservation(10L, 1L);

        assertEquals(5L, created.getId());
        assertEquals(ReservationStatus.WAITING, created.getStatus());
        assertEquals("1984", created.getBookTitle());
        assertEquals("Ahmet Yılmaz", created.getMemberName());
    }

    @Test
    void createReservation_whenBookInStock_shouldThrowRuleViolation() {
        when(memberClient.getMemberById(1L))
                .thenReturn(new MemberDto(1L, "Ahmet Yılmaz", "ahmet@kutuphane.com", "0555", "ACTIVE"));
        when(bookClient.getBookById(10L))
                .thenReturn(new BookDto(10L, "1984", "George Orwell", 2));

        assertThrows(BorrowingRuleViolationException.class,
                () -> reservationService.createReservation(10L, 1L));
        verify(reservationRepository, never()).save(any());
    }

    @Test
    void notifyNextWaitingMember_whenWaitingExists_shouldMarkNotifiedAndPublishAvailableEvent() {
        Reservation waiting = new Reservation(3L, 10L, "1984", 2L, "Ayşe Demir",
                ReservationStatus.WAITING, LocalDateTime.now().minusHours(2), null);
        when(reservationRepository.findFirstByBookIdAndStatusOrderByCreatedAtAsc(10L, ReservationStatus.WAITING))
                .thenReturn(Optional.of(waiting));
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));

        reservationService.notifyNextWaitingMember(10L);

        assertEquals(ReservationStatus.NOTIFIED, waiting.getStatus());
        assertNotNull(waiting.getNotifiedAt());
        verify(eventPublisher).publishBookAvailable(waiting);
    }

    @Test
    void cancelReservation_whenDifferentMember_shouldThrowAccessDenied() {
        Reservation existing = new Reservation(3L, 10L, "1984", 1L, "Ahmet Yılmaz",
                ReservationStatus.WAITING, LocalDateTime.now(), null);
        when(reservationRepository.findById(3L)).thenReturn(Optional.of(existing));

        assertThrows(BorrowingAccessDeniedException.class,
                () -> reservationService.cancelReservation(3L, "MEMBER", 2L));
        verify(reservationRepository, never()).save(any());
    }
}
