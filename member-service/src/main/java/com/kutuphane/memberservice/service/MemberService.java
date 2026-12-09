package com.kutuphane.memberservice.service;

import com.kutuphane.memberservice.client.BorrowingClient;
import com.kutuphane.memberservice.dto.MemberBorrowingStatusDto;
import com.kutuphane.memberservice.dto.MemberRequest;
import com.kutuphane.memberservice.entity.Member;
import com.kutuphane.memberservice.entity.MemberStatus;
import com.kutuphane.memberservice.exception.DuplicateEmailException;
import com.kutuphane.memberservice.exception.MemberInUseException;
import com.kutuphane.memberservice.exception.MemberNotFoundException;
import com.kutuphane.memberservice.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

// Üye yönetimi iş mantığı burada toplanır; Controller sadece HTTP isteklerini karşılar.
@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository memberRepository;
    private final BorrowingClient borrowingClient;

    // 1. Yeni üye oluştur
    public Member createMember(MemberRequest request) {
        String email = request.getEmail().trim();
        if (memberRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateEmailException(email);
        }

        Member member = new Member();
        member.setName(request.getName().trim());
        member.setEmail(email);
        member.setPhone(request.getPhone().trim());
        member.setMembershipDate(LocalDate.now());
        member.setStatus(request.getStatus() != null ? request.getStatus() : MemberStatus.ACTIVE);
        return memberRepository.save(member);
    }

    // 2. Tüm üyeleri listele
    public List<Member> getAllMembers() {
        return memberRepository.findAll();
    }

    // 2.5 Tüm üyeleri sayfalı getir
    public Page<Member> getAllMembers(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return memberRepository.findAll(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "id")));
    }

    // 3. ID'ye göre üye getir (yoksa 404)
    public Member getMemberById(Long id) {
        return memberRepository.findById(id)
                .orElseThrow(() -> new MemberNotFoundException(id));
    }

    // 4. Üye bilgilerini güncelle
    public Member updateMember(Long id, MemberRequest request) {
        Member member = getMemberById(id);

        String email = request.getEmail().trim();
        if (memberRepository.existsByEmailIgnoreCaseAndIdNot(email, id)) {
            throw new DuplicateEmailException(email);
        }

        member.setName(request.getName().trim());
        member.setEmail(email);
        member.setPhone(request.getPhone().trim());
        if (request.getStatus() != null) {
            member.setStatus(request.getStatus());
        }
        return memberRepository.save(member);
    }

    // 5. Üye durumunu güncelle (ACTIVE / SUSPENDED)
    public Member updateMemberStatus(Long id, MemberStatus status) {
        Member member = getMemberById(id);
        member.setStatus(status);
        return memberRepository.save(member);
    }

    // 6. Üye sil (aktif ödünç veya ödenmemiş ceza varsa 409 Conflict)
    public void deleteMember(Long id) {
        Member member = getMemberById(id);
        MemberBorrowingStatusDto borrowingStatus = borrowingClient.getMemberBorrowingStatus(id);
        if (borrowingStatus.hasActiveBorrowings()) {
            throw new MemberInUseException("Aktif veya gecikmiş ödünç kaydı bulunan üye silinemez! Üye ID: " + id);
        }
        if (borrowingStatus.hasUnpaidLateFees()) {
            throw new MemberInUseException("Ödenmemiş gecikme cezası bulunan üye silinemez! Üye ID: " + id);
        }
        memberRepository.delete(member);
    }
}
