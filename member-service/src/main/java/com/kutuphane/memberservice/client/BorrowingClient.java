package com.kutuphane.memberservice.client;

import com.kutuphane.memberservice.dto.MemberBorrowingStatusDto;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

// Üye silmeden önce Borrowing-Service'ten aktif ödünç veya ödenmemiş ceza durumunu sorgular.
@FeignClient(name = "borrowing-service", path = "/internal/borrowings", fallbackFactory = BorrowingClientFallbackFactory.class)
public interface BorrowingClient {

    @GetMapping("/member/{memberId}/has-active")
    MemberBorrowingStatusDto getMemberBorrowingStatus(@PathVariable("memberId") Long memberId);
}
