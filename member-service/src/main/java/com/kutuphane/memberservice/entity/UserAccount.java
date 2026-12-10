package com.kutuphane.memberservice.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Sisteme giriş yapabilen kullanıcı hesaplarını (BCrypt şifre hash'i ve rolüyle) saklar.
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 64, nullable = false, unique = true)
    private String username;

    @Column(name = "password_hash", length = 100, nullable = false)
    private String passwordHash;

    @Column(length = 20, nullable = false)
    private String role;

    @Column(name = "member_id")
    private Long memberId;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public UserAccount(String username, String passwordHash, String role, Long memberId) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.memberId = memberId;
        this.enabled = true;
        this.createdAt = LocalDateTime.now();
    }
}
