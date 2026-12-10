package com.kutuphane.memberservice.service;

import com.kutuphane.memberservice.dto.AuthRegisterRequest;
import com.kutuphane.memberservice.dto.AuthUserDto;
import com.kutuphane.memberservice.entity.Member;
import com.kutuphane.memberservice.entity.MemberStatus;
import com.kutuphane.memberservice.entity.UserAccount;
import com.kutuphane.memberservice.exception.DuplicateEmailException;
import com.kutuphane.memberservice.exception.DuplicateUsernameException;
import com.kutuphane.memberservice.exception.InvalidCredentialsException;
import com.kutuphane.memberservice.repository.MemberRepository;
import com.kutuphane.memberservice.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

// Kullanıcı girişi doğrulama (BCrypt) ve yeni üye kaydı işlemlerini yönetir.
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserAccountRepository userAccountRepository;
    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    public AuthUserDto verifyCredentials(String username, String rawPassword) {
        if (username == null || username.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new InvalidCredentialsException("Kullanıcı adı ve şifre zorunludur!");
        }

        UserAccount user = userAccountRepository.findByUsernameIgnoreCase(username.trim())
                .orElseThrow(() -> new InvalidCredentialsException("Kullanıcı adı veya şifre hatalı!"));

        if (!user.isEnabled()) {
            throw new InvalidCredentialsException("Bu kullanıcı hesabı devre dışı bırakılmış!");
        }

        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException("Kullanıcı adı veya şifre hatalı!");
        }

        return new AuthUserDto(user.getUsername(), user.getRole(), user.getMemberId());
    }

    @Transactional
    public AuthUserDto registerMemberUser(AuthRegisterRequest request) {
        String normalizedUsername = request.username().trim();
        String normalizedEmail = request.email().trim();

        if (userAccountRepository.existsByUsernameIgnoreCase(normalizedUsername)) {
            throw new DuplicateUsernameException(normalizedUsername);
        }
        if (memberRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new DuplicateEmailException(normalizedEmail);
        }

        Member member = new Member();
        member.setName(request.name().trim());
        member.setEmail(normalizedEmail);
        member.setPhone(request.phone().trim());
        member.setMembershipDate(LocalDate.now());
        member.setStatus(MemberStatus.ACTIVE);
        Member savedMember = memberRepository.save(member);

        String hash = passwordEncoder.encode(request.password());
        UserAccount user = new UserAccount(normalizedUsername, hash, "MEMBER", savedMember.getId());
        UserAccount savedUser = userAccountRepository.save(user);

        return new AuthUserDto(savedUser.getUsername(), savedUser.getRole(), savedUser.getMemberId());
    }
}
