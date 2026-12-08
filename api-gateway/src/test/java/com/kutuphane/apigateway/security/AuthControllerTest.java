package com.kutuphane.apigateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AuthControllerTest {

    private final JwtService jwtService = new JwtService(
            "test-gizli-anahtar-en-az-32-karakter-uzunlugunda",
            3600,
            new ObjectMapper());
    private final AuthController authController = new AuthController(
            jwtService,
            "test-admin-password",
            "test-librarian-password",
            "test-member1-password",
            "test-member2-password");

    @Test
    void login_whenValidCredentials_shouldReturn200AndJwtToken() {
        ResponseEntity<?> response = authController.login(
                new AuthController.LoginRequest("admin", "test-admin-password"),
                "cid-login-ok");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        AuthController.LoginResponse body = assertInstanceOf(AuthController.LoginResponse.class, response.getBody());
        assertEquals("admin", body.username());
        assertEquals("ADMIN", body.role());
        assertEquals("Bearer", body.tokenType());
        assertNotNull(body.token());

        JwtUser parsed = jwtService.parseAndValidate(body.token());
        assertEquals("admin", parsed.username());
        assertEquals("ADMIN", parsed.role());
    }

    @Test
    void login_whenWrongPassword_shouldReturn401WithCorrelationId() {
        ResponseEntity<?> response = authController.login(
                new AuthController.LoginRequest("admin", "yanlis"),
                "cid-login-err");

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        Map<?, ?> body = assertInstanceOf(Map.class, response.getBody());
        assertEquals(401, body.get("status"));
        assertEquals("cid-login-err", body.get("correlationId"));
    }

    @Test
    void currentUser_whenValidBearerToken_shouldReturn200WithJwtUser() {
        String token = jwtService.generateToken("member1", "MEMBER", 1L);

        ResponseEntity<?> response = authController.currentUser("Bearer " + token, "cid-me-ok");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        JwtUser user = assertInstanceOf(JwtUser.class, response.getBody());
        assertEquals("member1", user.username());
        assertEquals("MEMBER", user.role());
        assertEquals(1L, user.memberId());
    }

    @Test
    void currentUser_whenMissingOrInvalidToken_shouldReturn401WithCorrelationId() {
        ResponseEntity<?> missingResponse = authController.currentUser(null, "cid-me-missing");

        assertEquals(HttpStatus.UNAUTHORIZED, missingResponse.getStatusCode());
        Map<?, ?> missingBody = assertInstanceOf(Map.class, missingResponse.getBody());
        assertEquals("cid-me-missing", missingBody.get("correlationId"));

        ResponseEntity<?> invalidResponse = authController.currentUser("Bearer gecersiz-token", "cid-me-invalid");

        assertEquals(HttpStatus.UNAUTHORIZED, invalidResponse.getStatusCode());
        Map<?, ?> invalidBody = assertInstanceOf(Map.class, invalidResponse.getBody());
        assertEquals("cid-me-invalid", invalidBody.get("correlationId"));
    }
}
