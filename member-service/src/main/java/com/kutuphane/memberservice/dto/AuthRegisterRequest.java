package com.kutuphane.memberservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AuthRegisterRequest(
        @NotBlank(message = "Kullanıcı adı zorunludur!")
        @Size(min = 3, max = 50, message = "Kullanıcı adı 3 ile 50 karakter arasında olmalıdır!")
        String username,

        @NotBlank(message = "Şifre zorunludur!")
        @Size(min = 6, max = 100, message = "Şifre en az 6 karakter olmalıdır!")
        String password,

        @NotBlank(message = "Ad soyad zorunludur!")
        String name,

        @NotBlank(message = "E-posta adresi zorunludur!")
        @Email(message = "Geçerli bir e-posta adresi giriniz!")
        String email,

        @NotBlank(message = "Telefon numarası zorunludur!")
        String phone
) {
}
