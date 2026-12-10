package com.kutuphane.memberservice.dto;

public record AuthUserDto(
        String username,
        String role,
        Long memberId
) {
}
