package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.exception.BorrowingRuleViolationException;
import com.kutuphane.borrowingservice.exception.ReservationNotFoundException;
import com.kutuphane.borrowingservice.outbox.OutboxEvent;
import com.kutuphane.borrowingservice.outbox.OutboxEventService;
import com.kutuphane.borrowingservice.outbox.OutboxRelay;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import com.kutuphane.borrowingservice.repository.ReservationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

// Stokta olmayan kitaplar için rezervasyon sırası (FIFO) ve kitap iade edildiğinde
// sıradaki ilk üyeye RabbitMQ üzerinden BOOK_AVAILABLE bildirimi gönderimini yönetir.
@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationService {

    private static final List<BorrowingStatus> ACTIVE_BORROWING_STATUSES =
            List.of(BorrowingStatus.BORROWED, BorrowingStatus.OVERDUE);
    private static final List<ReservationStatus> ACTIVE_RESERVATION_STATUSES =
            List.of(ReservationStatus.WAITING, ReservationStatus.NOTIFIED);

    private final ReservationRepository reservationRepository;
    private final BorrowingRepository borrowingRepository;
    private final BookClient bookClient;
    private final MemberClient memberClient;
    private final OutboxEventService outboxEventService;
    private final OutboxRelay outboxRelay;
    private final TransactionTemplate transactionTemplate;

    private record CancelTxResult(Reservation reservation, Long outboxEventId) {
    }

    @Value("${borrowing.reservation-expiry-hours:48}")
    private long reservationExpiryHours = 48;

    // 1. Stoğu bitmiş kitap için sıraya gir
    public Reservation createReservation(Long bookId, Long memberId) {
        MemberDto member = memberClient.getMemberById(memberId);
        if (!"ACTIVE".equalsIgnoreCase(member.getStatus())) {
            throw new BorrowingRuleViolationException(
                    "Üyeliğiniz aktif olmadığı için rezervasyon oluşturamazsınız! Durum: " + member.getStatus());
        }

        BookDto book = bookClient.getBookById(bookId);
        if (book.getStock() != null && book.getStock() > 0) {
            throw new BorrowingRuleViolationException(
                    "Bu kitap şu an stokta mevcut (Stok: " + book.getStock() + "), doğrudan ödünç alabilirsiniz!");
        }

        if (borrowingRepository.existsByMemberIdAndBookIdAndStatusIn(memberId, bookId, ACTIVE_BORROWING_STATUSES)) {
            throw new BorrowingRuleViolationException("Bu kitap zaten sizde ödünçte bulunuyor!");
        }

        if (reservationRepository.existsByMemberIdAndBookIdAndStatusIn(memberId, bookId, ACTIVE_RESERVATION_STATUSES)) {
            throw new BorrowingRuleViolationException("Bu kitap için zaten aktif bir rezervasyonunuz bulunuyor!");
        }

        Reservation reservation = new Reservation();
        reservation.setBookId(book.getId());
        reservation.setBookTitle(book.getTitle());
        reservation.setMemberId(memberId);
        reservation.setMemberName(member.getName());
        reservation.setStatus(ReservationStatus.WAITING);
        reservation.setCreatedAt(LocalDateTime.now());

        Reservation saved = reservationRepository.save(reservation);
        log.info("Rezervasyon oluşturuldu: id={}, bookId={}, memberId={}", saved.getId(), bookId, memberId);
        return saved;
    }

    // 2. Kitap iade edildiğinde sırada bekleyen ilk üyeyi NOTIFIED olarak işaretle (RabbitMQ yayını transaction dışında yapılır)
    public Optional<Reservation> markNextWaitingMemberNotified(Long bookId) {
        if (bookId == null) {
            return Optional.empty();
        }
        return reservationRepository.findFirstByBookIdAndStatusOrderByCreatedAtAsc(bookId, ReservationStatus.WAITING)
                .map(reservation -> {
                    LocalDateTime now = LocalDateTime.now();
                    reservation.setStatus(ReservationStatus.NOTIFIED);
                    reservation.setNotifiedAt(now);
                    reservation.setExpiresAt(now.plusHours(reservationExpiryHours));
                    Reservation updated = reservationRepository.save(reservation);
                    log.info("Sıradaki üye bilgilendirme için işaretlendi: reservationId={}, bookId={}, memberId={}, expiresAt={}",
                            updated.getId(), bookId, updated.getMemberId(), updated.getExpiresAt());
                    return updated;
                });
    }

    // Kitap iade edildiğinde sırada bekleyen ilk üyeyi işaretler ve Outbox üzerinden BOOK_AVAILABLE bildirimi planlar
    public void notifyNextWaitingMember(Long bookId) {
        Long outboxId = transactionTemplate.execute(status -> markNextWaitingMemberAndEnqueue(bookId));
        outboxRelay.tryRelayNow(outboxId);
    }

    private Long markNextWaitingMemberAndEnqueue(Long bookId) {
        return markNextWaitingMemberNotified(bookId)
                .map(updated -> {
                    OutboxEvent outbox = outboxEventService.enqueueBookAvailable(updated);
                    return outbox != null ? outbox.getId() : null;
                })
                .orElse(null);
    }

    // 3. Üye beklediği kitabı ödünç aldığında rezervasyonu tamamlandı (FULFILLED) olarak kapat
    public void markReservationFulfilledIfPresent(Long memberId, Long bookId) {
        if (memberId == null || bookId == null) {
            return;
        }
        reservationRepository
                .findFirstByMemberIdAndBookIdAndStatusInOrderByCreatedAtAsc(memberId, bookId, ACTIVE_RESERVATION_STATUSES)
                .ifPresent(reservation -> {
                    reservation.setStatus(ReservationStatus.FULFILLED);
                    reservationRepository.save(reservation);
                    log.info("Rezervasyon tamamlandı: reservationId={}, bookId={}, memberId={}",
                            reservation.getId(), bookId, memberId);
                });
    }

    // 4. Rezervasyonları filtreleyerek listele
    public List<Reservation> getReservations(ReservationStatus status, Long memberId, Long bookId) {
        return reservationRepository.findWithFilters(status, memberId, bookId);
    }

    // 4.5 Rezervasyonları filtreleyerek sayfalı getir
    public Page<Reservation> getReservations(ReservationStatus status, Long memberId, Long bookId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return reservationRepository.findWithFilters(
                status,
                memberId,
                bookId,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    // 5. Rezervasyonu iptal et
    public Reservation cancelReservation(Long reservationId) {
        return cancelReservation(reservationId, null, null);
    }

    public Reservation cancelReservation(Long reservationId, String authRole, Long authMemberId) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ReservationNotFoundException(reservationId));

        if ("MEMBER".equalsIgnoreCase(authRole)
                && (authMemberId == null || !authMemberId.equals(reservation.getMemberId()))) {
            throw new BorrowingAccessDeniedException("Bu rezervasyonu iptal etme yetkiniz yok!");
        }

        if (!ACTIVE_RESERVATION_STATUSES.contains(reservation.getStatus())) {
            throw new BorrowingRuleViolationException(
                    "Yalnızca bekleyen veya bildirim gönderilmiş rezervasyonlar iptal edilebilir!");
        }

        boolean wasNotified = reservation.getStatus() == ReservationStatus.NOTIFIED;
        CancelTxResult result = transactionTemplate.execute(status -> {
            reservation.setStatus(ReservationStatus.CANCELLED);
            Reservation saved = reservationRepository.save(reservation);
            Long outboxId = wasNotified ? markNextWaitingMemberAndEnqueue(saved.getBookId()) : null;
            return new CancelTxResult(saved, outboxId);
        });
        if (result != null && result.outboxEventId() != null) {
            outboxRelay.tryRelayNow(result.outboxEventId());
        }
        return result != null ? result.reservation() : reservation;
    }

    // 6. Bildirim sonrası süresi dolan rezervasyonları EXPIRED yapıp sıradaki üyeye geçir
    @Scheduled(fixedRate = 60000)
    public void expireNotifiedReservations() {
        List<Reservation> expiredReservations = reservationRepository.findByStatusAndExpiresAtBefore(
                ReservationStatus.NOTIFIED, LocalDateTime.now());
        for (Reservation reservation : expiredReservations) {
            Long outboxId = transactionTemplate.execute(status -> {
                reservation.setStatus(ReservationStatus.EXPIRED);
                reservationRepository.save(reservation);
                log.info("Rezervasyon süresi doldu (EXPIRED): reservationId={}, bookId={}, memberId={}",
                        reservation.getId(), reservation.getBookId(), reservation.getMemberId());
                return markNextWaitingMemberAndEnqueue(reservation.getBookId());
            });
            outboxRelay.tryRelayNow(outboxId);
        }
    }

    public long countNotifiedReservations(Long bookId) {
        if (bookId == null) {
            return 0L;
        }
        return reservationRepository.countByBookIdAndStatus(bookId, ReservationStatus.NOTIFIED);
    }

    public boolean hasNotifiedReservation(Long bookId, Long memberId) {
        if (bookId == null || memberId == null) {
            return false;
        }
        return reservationRepository.existsByBookIdAndMemberIdAndStatus(bookId, memberId, ReservationStatus.NOTIFIED);
    }
}
