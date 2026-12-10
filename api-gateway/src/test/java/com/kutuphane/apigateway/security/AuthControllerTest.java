package com.kutuphane.apigateway.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock
    private GatewayAuthClient authClient;

    private JwtService jwtService;
    private AuthController authController;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(
                "test-jwt-secret-key-at-least-32-chars",
                3600,
                604800,
                new ObjectMapper()
        );
        authController = new AuthController(jwtService, authClient);
    }

    @Test
    void login_whenValidCredentials_shouldReturnAccessAndRefreshToken() {
        when(authClient.verifyCredentials("member1", "member123", "corr-1"))
                .thenReturn(Mono.just(new JwtUser("member1", "MEMBER", 1L)));

        ResponseEntity<?> response = authController.login(
                new AuthController.LoginRequest("member1", "member123"), "corr-1").block();

        assertNotNull(response);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthController.LoginResponse body = assertInstanceOf(AuthController.LoginResponse.class, response.getBody());
        assertEquals("member1", body.username());
        assertEquals("MEMBER", body.role());
        assertEquals(1L, body.memberId());
        assertNotNull(body.token());
        assertNotNull(body.refreshToken());
        assertEquals("member1", jwtService.parseAndValidate(body.token()).username());
        assertEquals("member1", jwtService.parseAndValidateRefreshToken(body.refreshToken()).username());
    }

    @Test
    void login_whenInvalidCredentials_shouldReturn401() {
        when(authClient.verifyCredentials("member1", "wrong", null))
                .thenReturn(Mono.error(new GatewayAuthClient.AuthBackendException(
                        HttpStatus.UNAUTHORIZED, "Kullanıcı adı veya şifre hatalı!")));

        ResponseEntity<?> response = authController.login(
                new AuthController.LoginRequest("member1", "wrong"), null).block();

        assertNotNull(response);
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }

    @Test
    void register_whenValid_shouldReturn201WithTokens() {
        when(authClient.registerMember(any(), eq("corr-reg")))
                .thenReturn(Mono.just(new JwtUser("yeniuye", "MEMBER", 9L)));

        ResponseEntity<?> response = authController.register(
                new AuthController.RegisterRequest("yeniuye", "sifre123", "Yeni Üye", "yeni@example.com", "05551112233"),
                "corr-reg").block();

        assertNotNull(response);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        AuthController.LoginResponse body = assertInstanceOf(AuthController.LoginResponse.class, response.getBody());
        assertEquals("yeniuye", body.username());
        assertEquals("MEMBER", body.role());
        assertEquals(9L, body.memberId());
        assertNotNull(body.token());
        assertNotNull(body.refreshToken());
    }

    @Test
    void register_whenMissingFields_shouldReturn400() {
        ResponseEntity<?> response = authController.register(
                new AuthController.RegisterRequest("yeniuye", "", "Yeni Üye", "yeni@example.com", "05551112233"),
                null).block();

        assertNotNull(response);
        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
    }

    @Test
    void refresh_whenValidRefreshToken_shouldIssueNewTokens() {
        String refreshToken = jwtService.generateRefreshToken("librarian", "LIBRARIAN", null);

        ResponseEntity<?> response = authController.refresh(
                new AuthController.RefreshRequest(refreshToken), "corr-ref");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthController.LoginResponse body = assertInstanceOf(AuthController.LoginResponse.class, response.getBody());
        assertEquals("librarian", body.username());
        assertEquals("LIBRARIAN", body.role());
        assertNotNull(body.token());
        assertNotNull(body.refreshToken());
    }

    @Test
    void refresh_whenAccessTokenPassedInsteadOfRefresh_shouldReturn401() {
        String accessToken = jwtService.generateToken("librarian", "LIBRARIAN", null);

        ResponseEntity<?> response = authController.refresh(
                new AuthController.RefreshRequest(accessToken), null);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }

    @Test
    void currentUser_whenValidBearerToken_shouldReturnUserInfo() {
        String token = jwtService.generateToken("admin", "ADMIN", null);
        ResponseEntity<?> response = authController.currentUser("Bearer " + token, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
    }
}
