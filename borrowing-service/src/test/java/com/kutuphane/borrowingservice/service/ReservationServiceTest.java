package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.exception.BorrowingRuleViolationException;
import com.kutuphane.borrowingservice.outbox.OutboxEvent;
import com.kutuphane.borrowingservice.outbox.OutboxEventService;
import com.kutuphane.borrowingservice.outbox.OutboxRelay;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import com.kutuphane.borrowingservice.repository.ReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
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
    private OutboxEventService outboxEventService;

    @Mock
    private OutboxRelay outboxRelay;

    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private ReservationService reservationService;

    @BeforeEach
    void setUp() {
        lenient().when(transactionTemplate.execute(any()))
                .thenAnswer(inv -> inv.<TransactionCallback<?>>getArgument(0).doInTransaction(mock(TransactionStatus.class)));
    }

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
        OutboxEvent outbox = new OutboxEvent();
        outbox.setId(55L);
        when(outboxEventService.enqueueBookAvailable(waiting)).thenReturn(outbox);

        reservationService.notifyNextWaitingMember(10L);

        assertEquals(ReservationStatus.NOTIFIED, waiting.getStatus());
        assertNotNull(waiting.getNotifiedAt());
        assertNotNull(waiting.getExpiresAt());
        verify(outboxEventService).enqueueBookAvailable(waiting);
        verify(outboxRelay).tryRelayNow(55L);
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

    @Test
    void cancelReservation_whenNotifiedCancelled_shouldNotifyNextWaitingMember() {
        Reservation notified = new Reservation(3L, 10L, "1984", 1L, "Ahmet Yılmaz",
                ReservationStatus.NOTIFIED, LocalDateTime.now().minusHours(5), LocalDateTime.now().minusHours(1));
        Reservation nextWaiting = new Reservation(4L, 10L, "1984", 2L, "Ayşe Demir",
                ReservationStatus.WAITING, LocalDateTime.now().minusHours(3), null);
        when(reservationRepository.findById(3L)).thenReturn(Optional.of(notified));
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.findFirstByBookIdAndStatusOrderByCreatedAtAsc(10L, ReservationStatus.WAITING))
                .thenReturn(Optional.of(nextWaiting));
        OutboxEvent outbox = new OutboxEvent();
        outbox.setId(66L);
        when(outboxEventService.enqueueBookAvailable(nextWaiting)).thenReturn(outbox);

        Reservation cancelled = reservationService.cancelReservation(3L, "MEMBER", 1L);

        assertEquals(ReservationStatus.CANCELLED, cancelled.getStatus());
        assertEquals(ReservationStatus.NOTIFIED, nextWaiting.getStatus());
        verify(outboxEventService).enqueueBookAvailable(nextWaiting);
        verify(outboxRelay).tryRelayNow(66L);
    }

    @Test
    void expireNotifiedReservations_whenExpired_shouldMarkExpiredAndNotifyNextWaiting() {
        Reservation expired = new Reservation(3L, 10L, "1984", 1L, "Ahmet Yılmaz",
                ReservationStatus.NOTIFIED, LocalDateTime.now().minusHours(60), LocalDateTime.now().minusHours(50));
        expired.setExpiresAt(LocalDateTime.now().minusHours(2));
        Reservation nextWaiting = new Reservation(4L, 10L, "1984", 2L, "Ayşe Demir",
                ReservationStatus.WAITING, LocalDateTime.now().minusHours(40), null);

        when(reservationRepository.findByStatusAndExpiresAtBefore(eq(ReservationStatus.NOTIFIED), any(LocalDateTime.class)))
                .thenReturn(List.of(expired));
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(reservationRepository.findFirstByBookIdAndStatusOrderByCreatedAtAsc(10L, ReservationStatus.WAITING))
                .thenReturn(Optional.of(nextWaiting));
        OutboxEvent outbox = new OutboxEvent();
        outbox.setId(77L);
        when(outboxEventService.enqueueBookAvailable(nextWaiting)).thenReturn(outbox);

        reservationService.expireNotifiedReservations();

        assertEquals(ReservationStatus.EXPIRED, expired.getStatus());
        assertEquals(ReservationStatus.NOTIFIED, nextWaiting.getStatus());
        assertNotNull(nextWaiting.getExpiresAt());
        verify(outboxEventService).enqueueBookAvailable(nextWaiting);
        verify(outboxRelay).tryRelayNow(77L);
    }

    @Test
    void getReservationsPaged_shouldClampPageAndSize() {
        when(reservationRepository.findWithFilters(isNull(), eq(1L), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        Page<Reservation> result = reservationService.getReservations(null, 1L, null, -1, 500);

        assertNotNull(result);
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(reservationRepository).findWithFilters(isNull(), eq(1L), isNull(), captor.capture());
        assertEquals(0, captor.getValue().getPageNumber());
        assertEquals(100, captor.getValue().getPageSize());
    }
}
