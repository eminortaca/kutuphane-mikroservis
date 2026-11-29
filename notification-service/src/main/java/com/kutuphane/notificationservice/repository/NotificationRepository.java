package com.kutuphane.notificationservice.repository;

import com.kutuphane.notificationservice.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findAllByOrderByCreatedAtDesc();

    List<Notification> findByMemberIdOrderByCreatedAtDesc(Long memberId);

    List<Notification> findByReadFalseOrderByCreatedAtDesc();

    List<Notification> findByMemberIdAndReadFalseOrderByCreatedAtDesc(Long memberId);
}
