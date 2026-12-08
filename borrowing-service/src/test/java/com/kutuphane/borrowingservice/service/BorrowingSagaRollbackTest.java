package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.event.BorrowingEvent;
import com.kutuphane.borrowingservice.event.BorrowingEventPublisher;
import com.kutuphane.borrowingservice.exception.BorrowingFailedException;
import com.kutuphane.borrowingservice.outbox.OutboxEvent;
import com.kutuphane.borrowingservice.outbox.OutboxEventRepository;
import com.kutuphane.borrowingservice.outbox.OutboxEventStatus;
import com.kutuphane.borrowingservice.outbox.OutboxRelay;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import com.kutuphane.borrowingservice.repository.ReservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = "eureka.client.enabled=false")
class BorrowingSagaRollbackTest {

    @Autowired
    private BorrowingService borrowingService;

    @Autowired
    private BorrowingRepository borrowingRepository;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxRelay outboxRelay;

    @MockitoBean
    private BookClient bookClient;

    @MockitoBean
    private MemberClient memberClient;

    @MockitoBean
    private RabbitTemplate rabbitTemplate;

    @MockitoSpyBean
    private ReservationService reservationService;

    @BeforeEach
    void setUp() {
        borrowingRepository.deleteAll();
        reservationRepository.deleteAll();
        outboxEventRepository.deleteAll();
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

        // Yerel DB transaction rollback edilmeli -> hayalet ödünç ve outbox kaydı kalmamalı
        assertEquals(0L, borrowingRepository.count());
        assertEquals(0L, outboxEventRepository.count());
        verify(bookClient).increaseStock(10L);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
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

        // Yerel DB transaction rollback edilmeli -> kayıt hâlâ BORROWED ve hayalet outbox kaydı yok
        Borrowing afterFailure = borrowingRepository.findById(saved.getId()).orElseThrow();
        assertEquals(BorrowingStatus.BORROWED, afterFailure.getStatus());
        assertNull(afterFailure.getReturnDate());
        assertEquals(0L, outboxEventRepository.count());
        verify(bookClient).increaseStock(10L);
        verify(bookClient).decreaseStock(10L);
        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class));
    }

    @Test
    void borrowBook_whenRabbitMqDownThenRecovers_shouldPersistPendingOutboxAndDeliverLater() {
        when(memberClient.getMemberById(1L))
                .thenReturn(new MemberDto(1L, "Ahmet Yılmaz", "ahmet@example.com", "0555", "ACTIVE"));
        when(bookClient.decreaseStock(10L))
                .thenReturn(new BookDto(10L, "Suç ve Ceza", "Dostoyevski", 2));
        doThrow(new AmqpConnectException(new RuntimeException("RabbitMQ geçici olarak kapalı")))
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class));

        Borrowing borrowed = borrowingService.borrowBook(10L, 1L, null, null);

        assertNotNull(borrowed.getId());
        assertEquals(1L, borrowingRepository.count());
        verify(bookClient, never()).increaseStock(anyLong());

        List<OutboxEvent> stored = outboxEventRepository.findAll();
        assertEquals(1, stored.size());
        OutboxEvent pending = stored.get(0);
        assertEquals(OutboxEventStatus.PENDING, pending.getStatus());
        assertEquals(1, pending.getRetryCount());
        String eventId = pending.getEventId();
        assertNotNull(eventId);

        // Tekrar deneme zamanını geçmişe çek ve RabbitMQ'yu ayağa kaldır
        pending.setNextAttemptAt(LocalDateTime.now().minusSeconds(1));
        outboxEventRepository.save(pending);
        reset(rabbitTemplate);

        int sent = outboxRelay.relayPendingEvents();

        assertEquals(1, sent);
        OutboxEvent delivered = outboxEventRepository.findByEventId(eventId).orElseThrow();
        assertEquals(OutboxEventStatus.SENT, delivered.getStatus());
        assertNotNull(delivered.getSentAt());

        ArgumentCaptor<BorrowingEvent> captor = ArgumentCaptor.forClass(BorrowingEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq(BorrowingEventPublisher.EXCHANGE_NAME),
                eq(BorrowingEventPublisher.ROUTING_KEY_BORROWED),
                captor.capture());
        assertEquals(eventId, captor.getValue().eventId());
    }
}
