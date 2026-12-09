package com.kutuphane.borrowingservice.service;

import com.kutuphane.borrowingservice.client.BookClient;
import com.kutuphane.borrowingservice.client.MemberClient;
import com.kutuphane.borrowingservice.dto.BookDto;
import com.kutuphane.borrowingservice.dto.MemberBorrowingStatusDto;
import com.kutuphane.borrowingservice.dto.MemberDto;
import com.kutuphane.borrowingservice.entity.Borrowing;
import com.kutuphane.borrowingservice.entity.BorrowingStatus;
import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.exception.BookAlreadyReturnedException;
import com.kutuphane.borrowingservice.exception.BorrowingAccessDeniedException;
import com.kutuphane.borrowingservice.exception.BorrowingFailedException;
import com.kutuphane.borrowingservice.exception.BorrowingNotFoundException;
import com.kutuphane.borrowingservice.exception.BorrowingRuleViolationException;
import com.kutuphane.borrowingservice.outbox.OutboxEvent;
import com.kutuphane.borrowingservice.outbox.OutboxEventService;
import com.kutuphane.borrowingservice.outbox.OutboxRelay;
import com.kutuphane.borrowingservice.repository.BorrowingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

// Ödünç alma, süre uzatma, gecikme takibi ve iade iş mantığı burada toplanır.
@Slf4j
@Service
@RequiredArgsConstructor
public class BorrowingService {

    private static final List<BorrowingStatus> ACTIVE_STATUSES =
            List.of(BorrowingStatus.BORROWED, BorrowingStatus.OVERDUE);
    private static final int MIN_DURATION_DAYS = 1;
    private static final int MAX_DURATION_DAYS = 60;

    private final BorrowingRepository borrowingRepository;
    private final BookClient bookClient;
    private final MemberClient memberClient;
    private final OutboxEventService outboxEventService;
    private final OutboxRelay outboxRelay;
    private final ReservationService reservationService;
    private final TransactionTemplate transactionTemplate;

    private record BorrowTxResult(Borrowing borrowing, Long outboxEventId) {
    }

    private record ReturnTxResult(Borrowing borrowing, List<Long> outboxEventIds) {
    }

    @Value("${borrowing.default-duration-days:14}")
    private int defaultDurationDays;

    @Value("${borrowing.renew-duration-days:7}")
    private int renewDurationDays;

    @Value("${borrowing.max-active-per-member:3}")
    private int maxActivePerMember;

    @Value("${borrowing.daily-late-fee:5.0}")
    private double dailyLateFee;

    // Kitap ödünç alma işlemi
    public Borrowing borrowBook(Long bookId, Long memberId, String borrowerName, Integer durationDays) {
        return borrowBook(bookId, memberId, borrowerName, durationDays, null);
    }

    public Borrowing borrowBook(Long bookId, Long memberId, String borrowerName, Integer durationDays, String authRole) {
        if (memberId == null && (borrowerName == null || borrowerName.isBlank())) {
            throw new IllegalArgumentException("Üye ID (memberId) veya ödünç alan adı (borrowerName) belirtilmelidir!");
        }
        if (durationDays != null) {
            if ("MEMBER".equalsIgnoreCase(authRole)) {
                throw new BorrowingAccessDeniedException(
                        "Ödünç süresini (durationDays) yalnızca ADMIN veya LIBRARIAN değiştirebilir!");
            }
            if (durationDays < MIN_DURATION_DAYS || durationDays > MAX_DURATION_DAYS) {
                throw new IllegalArgumentException(
                        "Ödünç süresi " + MIN_DURATION_DAYS + " ile " + MAX_DURATION_DAYS + " gün arasında olmalıdır!");
            }
        }

        // Gecikmiş kayıtların güncel olduğundan emin ol
        markOverdueBorrowings();

        // 1. ADIM: Üye ve ödünç alma kurallarını doğrula
        String resolvedBorrowerName = validateBorrowerAndResolveName(bookId, memberId, borrowerName);

        // 1.5 ADIM: Rezervasyon önceliği kontrolü (bildirim gönderilmiş üye için ayrılan kopyayı koru)
        long notifiedCount = reservationService.countNotifiedReservations(bookId);
        if (notifiedCount > 0 && !reservationService.hasNotifiedReservation(bookId, memberId)) {
            BookDto bookSnapshot = bookClient.getBookById(bookId);
            if (bookSnapshot.getStock() != null && bookSnapshot.getStock() <= notifiedCount) {
                throw new BorrowingRuleViolationException(
                        "Bu kitap şu an rezervasyon sırasındaki başka bir üye için ayrılmıştır!");
            }
        }

        // 2. ADIM: Book-Service'e git ve kitabın stoğunu atomik olarak 1 düşür!
        // Kitap yoksa 404, stok yoksa 409 döner.
        BookDto book = bookClient.decreaseStock(bookId);

        // 3. ADIM: Kendi veritabanımıza (borrowingdb) ödünç alma kaydını yaz!
        int days = (durationDays != null) ? durationDays : defaultDurationDays;
        LocalDate borrowDate = LocalDate.now();
        LocalDate dueDate = borrowDate.plusDays(days);
        boolean isAlreadyOverdue = borrowDate.isAfter(dueDate);

        Borrowing borrowing = new Borrowing();
        borrowing.setBookId(book.getId());
        borrowing.setBookTitle(book.getTitle());
        borrowing.setMemberId(memberId);
        borrowing.setBorrowerName(resolvedBorrowerName);
        borrowing.setBorrowDate(borrowDate);
        borrowing.setDueDate(dueDate);
        borrowing.setReturnDate(null);
        borrowing.setRenewCount(0);
        borrowing.setLateFee(isAlreadyOverdue ? calculateLateFee(dueDate, borrowDate) : 0.0);
        borrowing.setLateFeePaid(false);
        borrowing.setStatus(isAlreadyOverdue ? BorrowingStatus.OVERDUE : BorrowingStatus.BORROWED);

        BorrowTxResult txResult;
        try {
            txResult = transactionTemplate.execute(status -> {
                Borrowing persisted = borrowingRepository.save(borrowing);
                reservationService.markReservationFulfilledIfPresent(memberId, bookId);
                OutboxEvent outbox = outboxEventService.enqueueBookBorrowed(persisted);
                return new BorrowTxResult(persisted, outbox != null ? outbox.getId() : null);
            });
        } catch (Exception ex) {
            // 4. ADIM (TELAFİ): Stok düştü ama yerel DB işlemi başarısız (transaction rollback edildi) -> stoğu geri ver!
            log.error("Ödünç kaydı yazılamadı, stok geri veriliyor. bookId={}", bookId, ex);
            compensateIncreaseStock(bookId);
            throw new BorrowingFailedException("Ödünç alma kaydı oluşturulamadı, işlem geri alındı.");
        }

        // Olay DB'ye atomik olarak yazıldı; commit sonrası gecikmesiz RabbitMQ teslimatı denenir.
        outboxRelay.tryRelayNow(txResult.outboxEventId());
        return txResult.borrowing();
    }

    // Ödünç süresini uzatma (max 1 kez)
    public Borrowing renewBorrowing(Long borrowingId) {
        return renewBorrowing(borrowingId, null, null);
    }

    public Borrowing renewBorrowing(Long borrowingId, String authRole, Long authMemberId) {
        markOverdueBorrowings();

        Borrowing borrowing = findBorrowingOrThrow(borrowingId);
        validateOwnership(borrowing, authRole, authMemberId);

        if (borrowing.getStatus() == BorrowingStatus.RETURNED) {
            throw new BookAlreadyReturnedException(borrowingId);
        }
        if (borrowing.getStatus() == BorrowingStatus.OVERDUE
                || (borrowing.getDueDate() != null && LocalDate.now().isAfter(borrowing.getDueDate()))) {
            throw new BorrowingRuleViolationException("Teslim süresi geçmiş (gecikmiş) kitapların süresi uzatılamaz!");
        }

        int currentRenewCount = borrowing.getRenewCount() != null ? borrowing.getRenewCount() : 0;
        if (currentRenewCount >= 1) {
            throw new BorrowingRuleViolationException("Bir kitabın ödünç süresi en fazla 1 kez uzatılabilir!");
        }

        LocalDate baseDueDate = borrowing.getDueDate() != null ? borrowing.getDueDate() : LocalDate.now();
        borrowing.setDueDate(baseDueDate.plusDays(renewDurationDays));
        borrowing.setRenewCount(currentRenewCount + 1);
        return borrowingRepository.save(borrowing);
    }

    // Kitap iade etme işlemi
    public Borrowing returnBook(Long borrowingId) {
        return returnBook(borrowingId, null, null);
    }

    public Borrowing returnBook(Long borrowingId, String authRole, Long authMemberId) {
        Borrowing borrowing = findBorrowingOrThrow(borrowingId);
        validateOwnership(borrowing, authRole, authMemberId);

        if (borrowing.getStatus() == BorrowingStatus.RETURNED) {
            throw new BookAlreadyReturnedException(borrowingId);
        }

        // Book-Service'e git ve kitabın stoğunu 1 artır!
        bookClient.increaseStock(borrowing.getBookId());

        LocalDate returnDate = LocalDate.now();
        borrowing.setStatus(BorrowingStatus.RETURNED);
        borrowing.setReturnDate(returnDate);
        borrowing.setLateFee(calculateLateFee(borrowing.getDueDate(), returnDate));

        ReturnTxResult returnResult;
        try {
            returnResult = transactionTemplate.execute(status -> {
                Borrowing persisted = borrowingRepository.save(borrowing);
                Reservation notified = reservationService.markNextWaitingMemberNotified(persisted.getBookId())
                        .orElse(null);
                List<Long> outboxIds = new ArrayList<>();
                OutboxEvent returnedOutbox = outboxEventService.enqueueBookReturned(persisted);
                if (returnedOutbox != null && returnedOutbox.getId() != null) {
                    outboxIds.add(returnedOutbox.getId());
                }
                if (notified != null) {
                    OutboxEvent availableOutbox = outboxEventService.enqueueBookAvailable(notified);
                    if (availableOutbox != null && availableOutbox.getId() != null) {
                        outboxIds.add(availableOutbox.getId());
                    }
                }
                return new ReturnTxResult(persisted, outboxIds);
            });
        } catch (ObjectOptimisticLockingFailureException ex) {
            // TELAFİ: Stok artırıldı ama eşzamanlı iade çakıştı (transaction rollback edildi) -> artırılan stoğu geri düşür ve 409 fırlat
            log.error("Eşzamanlı iade çakışması, stok tekrar düşürülüyor. borrowingId={}, bookId={}",
                    borrowingId, borrowing.getBookId(), ex);
            compensateDecreaseStock(borrowing.getBookId());
            throw ex;
        } catch (Exception ex) {
            // TELAFİ: Stok artırıldı ama yerel DB işlemi başarısız (transaction rollback edildi) -> artırılan stoğu geri düşür
            log.error("İade kaydı güncellenemedi, stok tekrar düşürülüyor. borrowingId={}, bookId={}",
                    borrowingId, borrowing.getBookId(), ex);
            compensateDecreaseStock(borrowing.getBookId());
            throw new BorrowingFailedException("Kitap iade kaydı güncellenemedi, işlem geri alındı.");
        }

        // Olaylar DB'ye atomik olarak yazıldı; commit sonrası gecikmesiz RabbitMQ teslimatı denenir.
        outboxRelay.tryRelayAllNow(returnResult.outboxEventIds());
        return returnResult.borrowing();
    }

    // Ödünç kayıtlarını opsiyonel status ve memberId filtreleriyle listele (GET yan etkisi olmadan)
    public List<Borrowing> getAllBorrowings(BorrowingStatus status, Long memberId) {
        return borrowingRepository.findWithFilters(status, memberId);
    }

    // Ödünç kayıtlarını opsiyonel status ve memberId filtreleriyle sayfalı getir (GET yan etkisi olmadan)
    public Page<Borrowing> getAllBorrowings(BorrowingStatus status, Long memberId, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return borrowingRepository.findWithFilters(
                status,
                memberId,
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "id")));
    }

    // ID'ye göre ödünç kaydı getir (yoksa 404, GET yan etkisi olmadan)
    public Borrowing getBorrowingById(Long borrowingId) {
        return getBorrowingById(borrowingId, null, null);
    }

    public Borrowing getBorrowingById(Long borrowingId, String authRole, Long authMemberId) {
        Borrowing borrowing = findBorrowingOrThrow(borrowingId);
        validateOwnership(borrowing, authRole, authMemberId);
        return borrowing;
    }

    // Gecikme cezasını ödendi olarak işaretle (yalnızca ADMIN veya LIBRARIAN)
    public Borrowing payLateFee(Long borrowingId) {
        return payLateFee(borrowingId, null);
    }

    public Borrowing payLateFee(Long borrowingId, String authRole) {
        if ("MEMBER".equalsIgnoreCase(authRole)) {
            throw new BorrowingAccessDeniedException(
                    "Gecikme cezası ödeme işlemini yalnızca ADMIN veya LIBRARIAN onaylayabilir!");
        }

        Borrowing borrowing = findBorrowingOrThrow(borrowingId);
        if (borrowing.getStatus() != BorrowingStatus.RETURNED) {
            throw new BorrowingRuleViolationException(
                    "Gecikme cezası yalnızca kitap iade edildikten sonra ödenebilir!");
        }
        if (borrowing.getLateFee() == null || borrowing.getLateFee() <= 0.0) {
            throw new BorrowingRuleViolationException("Bu ödünç kaydına ait gecikme cezası bulunmamaktadır!");
        }
        if (Boolean.TRUE.equals(borrowing.getLateFeePaid())) {
            throw new BorrowingRuleViolationException("Bu ödünç kaydının gecikme cezası zaten ödenmiş!");
        }

        borrowing.setLateFeePaid(true);
        return borrowingRepository.save(borrowing);
    }

    // Üye silinmeden önce aktif ödünç veya ödenmemiş ceza kontrolü için kullanılır
    public MemberBorrowingStatusDto getMemberBorrowingStatus(Long memberId) {
        boolean hasActive = borrowingRepository.countByMemberIdAndStatusIn(memberId, ACTIVE_STATUSES) > 0;
        boolean hasUnpaid = borrowingRepository.hasUnpaidLateFeeByMemberId(memberId);
        return new MemberBorrowingStatusDto(hasActive, hasUnpaid);
    }

    private void validateOwnership(Borrowing borrowing, String authRole, Long authMemberId) {
        if ("MEMBER".equalsIgnoreCase(authRole)
                && (authMemberId == null || !authMemberId.equals(borrowing.getMemberId()))) {
            throw new BorrowingAccessDeniedException("Bu ödünç kaydına erişim yetkiniz yok!");
        }
    }

    // Periyodik olarak (dakikada bir) teslim tarihi geçmiş kayıtları OVERDUE olarak işaretler
    @Scheduled(fixedRate = 60000)
    public void markOverdueBorrowings() {
        LocalDate today = LocalDate.now();
        List<Borrowing> activeBorrowings = borrowingRepository.findByStatusIn(ACTIVE_STATUSES);
        List<Borrowing> updated = new ArrayList<>();
        List<Borrowing> newlyOverdue = new ArrayList<>();

        for (Borrowing borrowing : activeBorrowings) {
            if (borrowing.getDueDate() != null && today.isAfter(borrowing.getDueDate())) {
                double fee = calculateLateFee(borrowing.getDueDate(), today);
                boolean becameOverdueNow = borrowing.getStatus() != BorrowingStatus.OVERDUE;
                if (becameOverdueNow
                        || borrowing.getLateFee() == null
                        || Double.compare(borrowing.getLateFee(), fee) != 0) {
                    borrowing.setStatus(BorrowingStatus.OVERDUE);
                    borrowing.setLateFee(fee);
                    updated.add(borrowing);
                    if (becameOverdueNow) {
                        newlyOverdue.add(borrowing);
                    }
                }
            }
        }

        if (!updated.isEmpty()) {
            List<Long> outboxIds = transactionTemplate.execute(status -> {
                borrowingRepository.saveAll(updated);
                List<Long> ids = new ArrayList<>();
                for (Borrowing overdue : newlyOverdue) {
                    OutboxEvent outbox = outboxEventService.enqueueBookOverdue(overdue);
                    if (outbox != null && outbox.getId() != null) {
                        ids.add(outbox.getId());
                    }
                }
                return ids;
            });
            outboxRelay.tryRelayAllNow(outboxIds);
            log.info("{} adet gecikmiş ödünç kaydı OVERDUE olarak güncellendi.", updated.size());
        }
    }

    private Borrowing findBorrowingOrThrow(Long borrowingId) {
        return borrowingRepository.findById(borrowingId)
                .orElseThrow(() -> new BorrowingNotFoundException(borrowingId));
    }

    private String validateBorrowerAndResolveName(Long bookId, Long memberId, String borrowerName) {
        if (memberId != null) {
            MemberDto member = memberClient.getMemberById(memberId);
            if (!"ACTIVE".equalsIgnoreCase(member.getStatus())) {
                throw new BorrowingRuleViolationException(
                        "Üyeliğiniz aktif olmadığı için kitap ödünç alamazsınız! Durum: " + member.getStatus());
            }

            boolean hasOverdue = borrowingRepository.existsByMemberIdAndStatus(memberId, BorrowingStatus.OVERDUE);
            boolean hasUnpaidLateFee = borrowingRepository.hasUnpaidLateFeeByMemberId(memberId);
            boolean hasSameBook = borrowingRepository.existsByMemberIdAndBookIdAndStatusIn(memberId, bookId, ACTIVE_STATUSES);
            long activeCount = borrowingRepository.countByMemberIdAndStatusIn(memberId, ACTIVE_STATUSES);
            assertBorrowerRules(hasOverdue, hasUnpaidLateFee, hasSameBook, activeCount, bookId);
            return member.getName();
        }

        String normalizedName = borrowerName.trim();
        boolean hasOverdue = borrowingRepository.existsByBorrowerNameIgnoreCaseAndStatus(normalizedName, BorrowingStatus.OVERDUE);
        boolean hasUnpaidLateFee = borrowingRepository.hasUnpaidLateFeeByBorrowerName(normalizedName);
        boolean hasSameBook = borrowingRepository.existsByBorrowerNameIgnoreCaseAndBookIdAndStatusIn(
                normalizedName, bookId, ACTIVE_STATUSES);
        long activeCount = borrowingRepository.countByBorrowerNameIgnoreCaseAndStatusIn(normalizedName, ACTIVE_STATUSES);
        assertBorrowerRules(hasOverdue, hasUnpaidLateFee, hasSameBook, activeCount, bookId);
        return normalizedName;
    }

    private void assertBorrowerRules(
            boolean hasOverdue,
            boolean hasUnpaidLateFee,
            boolean hasSameBook,
            long activeCount,
            Long bookId) {
        if (hasOverdue) {
            throw new BorrowingRuleViolationException(
                    "Gecikmiş (iade süresi geçmiş) kitabınız bulunduğu için yeni kitap ödünç alamazsınız!");
        }
        if (hasUnpaidLateFee) {
            throw new BorrowingRuleViolationException(
                    "Ödenmemiş gecikme cezanız bulunduğu için yeni kitap ödünç alamazsınız! Lütfen önce cezanızı ödeyin.");
        }
        if (hasSameBook) {
            throw new BorrowingRuleViolationException(
                    "Bu kitabı zaten ödünç aldınız ve henüz iade etmediniz! Kitap ID: " + bookId);
        }
        if (activeCount >= maxActivePerMember) {
            throw new BorrowingRuleViolationException(
                    "Bir üye aynı anda en fazla " + maxActivePerMember + " kitap ödünç alabilir!");
        }
    }

    private double calculateLateFee(LocalDate dueDate, LocalDate referenceDate) {
        if (dueDate == null || !referenceDate.isAfter(dueDate)) {
            return 0.0;
        }
        long overdueDays = ChronoUnit.DAYS.between(dueDate, referenceDate);
        return overdueDays * dailyLateFee;
    }

    // Düşürülen stoğu geri verir (ödünç alma başarısız olunca).
    private void compensateIncreaseStock(Long bookId) {
        try {
            bookClient.increaseStock(bookId);
        } catch (Exception compensationEx) {
            log.error("!!! TELAFİ BAŞARISIZ: bookId={} için stok geri verilemedi, ELLE DÜZELTİLMELİ!",
                    bookId, compensationEx);
        }
    }

    // Artırılan stoğu geri düşürür (iade kaydı yazılamazsa).
    private void compensateDecreaseStock(Long bookId) {
        try {
            bookClient.decreaseStock(bookId);
        } catch (Exception compensationEx) {
            log.error("!!! İADE TELAFİSİ BAŞARISIZ: bookId={} için artırılan stok geri alınamadı, ELLE DÜZELTİLMELİ!",
                    bookId, compensationEx);
        }
    }
}
