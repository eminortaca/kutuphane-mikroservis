package com.kutuphane.memberservice.config;

import com.kutuphane.memberservice.entity.Member;
import com.kutuphane.memberservice.entity.MemberStatus;
import com.kutuphane.memberservice.entity.UserAccount;
import com.kutuphane.memberservice.repository.MemberRepository;
import com.kutuphane.memberservice.repository.UserAccountRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

// Uygulama ilk kez boş veritabanıyla açıldığında örnek üyeleri ve BCrypt ile hashlenmiş
// başlangıç kullanıcı hesaplarını otomatik yükler.
@Slf4j
@Component
public class DataSeeder implements CommandLineRunner {

    private final MemberRepository memberRepository;
    private final UserAccountRepository userAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final String adminPassword;
    private final String librarianPassword;
    private final String member1Password;
    private final String member2Password;

    public DataSeeder(
            MemberRepository memberRepository,
            UserAccountRepository userAccountRepository,
            PasswordEncoder passwordEncoder,
            @Value("${security.demo-users.admin-password}") String adminPassword,
            @Value("${security.demo-users.librarian-password}") String librarianPassword,
            @Value("${security.demo-users.member1-password}") String member1Password,
            @Value("${security.demo-users.member2-password}") String member2Password) {
        this.memberRepository = memberRepository;
        this.userAccountRepository = userAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.adminPassword = adminPassword;
        this.librarianPassword = librarianPassword;
        this.member1Password = member1Password;
        this.member2Password = member2Password;
    }

    @Override
    public void run(String... args) {
        if (memberRepository.count() == 0) {
            LocalDate today = LocalDate.now();
            List<Member> sampleMembers = List.of(
                    new Member(null, "Ahmet Yılmaz", "ahmet@kutuphane.com", "0555 111 2233", today.minusMonths(4), MemberStatus.ACTIVE),
                    new Member(null, "Ayşe Demir", "ayse@kutuphane.com", "0555 444 5566", today.minusMonths(2), MemberStatus.ACTIVE),
                    new Member(null, "Mehmet Kaya", "mehmet@kutuphane.com", "0555 777 8899", today.minusDays(15), MemberStatus.SUSPENDED)
            );
            memberRepository.saveAll(sampleMembers);
            log.info("Başlangıç verisi yüklendi: {} örnek üye eklendi.", sampleMembers.size());
        }

        if (userAccountRepository.count() == 0) {
            List<UserAccount> sampleUsers = List.of(
                    new UserAccount("admin", passwordEncoder.encode(adminPassword), "ADMIN", null),
                    new UserAccount("librarian", passwordEncoder.encode(librarianPassword), "LIBRARIAN", null),
                    new UserAccount("member1", passwordEncoder.encode(member1Password), "MEMBER", 1L),
                    new UserAccount("member2", passwordEncoder.encode(member2Password), "MEMBER", 2L)
            );
            userAccountRepository.saveAll(sampleUsers);
            log.info("Başlangıç kullanıcı hesapları BCrypt ile yüklendi: {} hesap.", sampleUsers.size());
        }
    }
}
