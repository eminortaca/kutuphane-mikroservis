package com.kutuphane.notificationservice.repository;

import com.kutuphane.notificationservice.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Optional<Notification> findByEventId(String eventId);

    List<Notification> findAllByOrderByCreatedAtDesc();

    List<Notification> findByMemberIdOrderByCreatedAtDesc(Long memberId);

    List<Notification> findByReadFalseOrderByCreatedAtDesc();

    List<Notification> findByMemberIdAndReadFalseOrderByCreatedAtDesc(Long memberId);
}
