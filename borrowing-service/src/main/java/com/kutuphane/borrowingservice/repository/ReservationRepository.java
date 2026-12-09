package com.kutuphane.borrowingservice.repository;

import com.kutuphane.borrowingservice.entity.Reservation;
import com.kutuphane.borrowingservice.entity.ReservationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    boolean existsByMemberIdAndBookIdAndStatusIn(Long memberId, Long bookId, Collection<ReservationStatus> statuses);

    // Kitap iade edildiğinde sırada en uzun süredir bekleyen ilk üyeyi bulur (FIFO)
    Optional<Reservation> findFirstByBookIdAndStatusOrderByCreatedAtAsc(Long bookId, ReservationStatus status);

    Optional<Reservation> findFirstByMemberIdAndBookIdAndStatusInOrderByCreatedAtAsc(
            Long memberId, Long bookId, Collection<ReservationStatus> statuses);

    List<Reservation> findByStatusAndExpiresAtBefore(ReservationStatus status, LocalDateTime cutoff);

    long countByBookIdAndStatus(Long bookId, ReservationStatus status);

    boolean existsByBookIdAndMemberIdAndStatus(Long bookId, Long memberId, ReservationStatus status);

    @Query("""
            SELECT r FROM Reservation r
            WHERE (:status IS NULL OR r.status = :status)
              AND (:memberId IS NULL OR r.memberId = :memberId)
              AND (:bookId IS NULL OR r.bookId = :bookId)
            ORDER BY r.createdAt DESC
            """)
    List<Reservation> findWithFilters(
            @Param("status") ReservationStatus status,
            @Param("memberId") Long memberId,
            @Param("bookId") Long bookId);

    @Query("""
            SELECT r FROM Reservation r
            WHERE (:status IS NULL OR r.status = :status)
              AND (:memberId IS NULL OR r.memberId = :memberId)
              AND (:bookId IS NULL OR r.bookId = :bookId)
            """)
    Page<Reservation> findWithFilters(
            @Param("status") ReservationStatus status,
            @Param("memberId") Long memberId,
            @Param("bookId") Long bookId,
            Pageable pageable);
}
