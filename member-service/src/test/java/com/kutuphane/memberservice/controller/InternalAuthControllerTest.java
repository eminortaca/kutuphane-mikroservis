package com.kutuphane.memberservice.controller;

import com.kutuphane.memberservice.dto.AuthUserDto;
import com.kutuphane.memberservice.exception.DuplicateUsernameException;
import com.kutuphane.memberservice.exception.InvalidCredentialsException;
import com.kutuphane.memberservice.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalAuthController.class)
class InternalAuthControllerTest {

    private static final String INTERNAL_SECRET = "test-internal-secret";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @Test
    void verify_whenMissingSecret_shouldReturn403() throws Exception {
        mockMvc.perform(post("/internal/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"member1","password":"secret"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void verify_whenWrongSecret_shouldReturn403() throws Exception {
        mockMvc.perform(post("/internal/auth/verify")
                        .header("X-Internal-Secret", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"member1","password":"secret"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void verify_whenValidCredentials_shouldReturn200() throws Exception {
        when(authService.verifyCredentials("member1", "secret"))
                .thenReturn(new AuthUserDto("member1", "MEMBER", 1L));

        mockMvc.perform(post("/internal/auth/verify")
                        .header("X-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"member1","password":"secret"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("member1"))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.memberId").value(1));
    }

    @Test
    void verify_whenInvalidCredentials_shouldReturn401() throws Exception {
        when(authService.verifyCredentials("member1", "wrong"))
                .thenThrow(new InvalidCredentialsException("Kullanıcı adı veya şifre hatalı!"));

        mockMvc.perform(post("/internal/auth/verify")
                        .header("X-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"member1","password":"wrong"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void register_whenValid_shouldReturn201() throws Exception {
        when(authService.registerMemberUser(any()))
                .thenReturn(new AuthUserDto("yeniuye", "MEMBER", 5L));

        mockMvc.perform(post("/internal/auth/register")
                        .header("X-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "yeniuye",
                                  "password": "password123",
                                  "name": "Yeni Üye",
                                  "email": "yeni@example.com",
                                  "phone": "05551234567"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("yeniuye"))
                .andExpect(jsonPath("$.memberId").value(5));
    }

    @Test
    void register_whenDuplicateUsername_shouldReturn409() throws Exception {
        when(authService.registerMemberUser(any()))
                .thenThrow(new DuplicateUsernameException("yeniuye"));

        mockMvc.perform(post("/internal/auth/register")
                        .header("X-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "username": "yeniuye",
                                  "password": "password123",
                                  "name": "Yeni Üye",
                                  "email": "yeni@example.com",
                                  "phone": "05551234567"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }
}
