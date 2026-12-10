package com.kutuphane.memberservice.dto;

import jakarta.validation.constraints.NotBlank;

public record AuthVerifyRequest(
        @NotBlank(message = "Kullanıcı adı zorunludur!") String username,
        @NotBlank(message = "Şifre zorunludur!") String password
) {
}
