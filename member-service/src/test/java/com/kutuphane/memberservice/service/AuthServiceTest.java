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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserAccountRepository userAccountRepository;

    @Mock
    private MemberRepository memberRepository;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthService(userAccountRepository, memberRepository, passwordEncoder);
    }

    @Test
    void verifyCredentials_whenValid_shouldReturnUserDto() {
        String encoded = passwordEncoder.encode("sifre123");
        UserAccount account = new UserAccount("member1", encoded, "MEMBER", 1L);
        when(userAccountRepository.findByUsernameIgnoreCase("member1")).thenReturn(Optional.of(account));

        AuthUserDto result = authService.verifyCredentials("member1", "sifre123");

        assertEquals("member1", result.username());
        assertEquals("MEMBER", result.role());
        assertEquals(1L, result.memberId());
    }

    @Test
    void verifyCredentials_whenWrongPassword_shouldThrowInvalidCredentials() {
        String encoded = passwordEncoder.encode("dogruSifre");
        UserAccount account = new UserAccount("member1", encoded, "MEMBER", 1L);
        when(userAccountRepository.findByUsernameIgnoreCase("member1")).thenReturn(Optional.of(account));

        assertThrows(InvalidCredentialsException.class,
                () -> authService.verifyCredentials("member1", "yanlisSifre"));
    }

    @Test
    void verifyCredentials_whenDisabledUser_shouldThrowInvalidCredentials() {
        String encoded = passwordEncoder.encode("sifre123");
        UserAccount account = new UserAccount("member1", encoded, "MEMBER", 1L);
        account.setEnabled(false);
        when(userAccountRepository.findByUsernameIgnoreCase("member1")).thenReturn(Optional.of(account));

        assertThrows(InvalidCredentialsException.class,
                () -> authService.verifyCredentials("member1", "sifre123"));
    }

    @Test
    void registerMemberUser_whenValid_shouldCreateMemberAndBCryptUserAccount() {
        AuthRegisterRequest request = new AuthRegisterRequest(
                "yeniuye", "gizli123", "Ayşe Demir", "ayse@example.com", "05559998877");

        when(userAccountRepository.existsByUsernameIgnoreCase("yeniuye")).thenReturn(false);
        when(memberRepository.existsByEmailIgnoreCase("ayse@example.com")).thenReturn(false);
        when(memberRepository.save(any(Member.class))).thenAnswer(inv -> {
            Member m = inv.getArgument(0);
            return new Member(10L, m.getName(), m.getEmail(), m.getPhone(), LocalDate.now(), MemberStatus.ACTIVE);
        });
        when(userAccountRepository.save(any(UserAccount.class))).thenAnswer(inv -> inv.getArgument(0));

        AuthUserDto dto = authService.registerMemberUser(request);

        assertEquals("yeniuye", dto.username());
        assertEquals("MEMBER", dto.role());
        assertEquals(10L, dto.memberId());

        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        UserAccount savedAccount = captor.getValue();
        assertNotEquals("gizli123", savedAccount.getPasswordHash());
        assertTrue(passwordEncoder.matches("gizli123", savedAccount.getPasswordHash()));
    }

    @Test
    void registerMemberUser_whenDuplicateUsername_shouldThrowDuplicateUsername() {
        AuthRegisterRequest request = new AuthRegisterRequest(
                "admin", "gizli123", "Ayşe Demir", "ayse@example.com", "05559998877");
        when(userAccountRepository.existsByUsernameIgnoreCase("admin")).thenReturn(true);

        assertThrows(DuplicateUsernameException.class, () -> authService.registerMemberUser(request));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void registerMemberUser_whenDuplicateEmail_shouldThrowDuplicateEmail() {
        AuthRegisterRequest request = new AuthRegisterRequest(
                "yeniuye", "gizli123", "Ayşe Demir", "ayse@example.com", "05559998877");
        when(userAccountRepository.existsByUsernameIgnoreCase("yeniuye")).thenReturn(false);
        when(memberRepository.existsByEmailIgnoreCase("ayse@example.com")).thenReturn(true);

        assertThrows(DuplicateEmailException.class, () -> authService.registerMemberUser(request));
        verify(userAccountRepository, never()).save(any());
    }
}
