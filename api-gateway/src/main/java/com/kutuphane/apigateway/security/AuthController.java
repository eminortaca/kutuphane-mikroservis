package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

// API Gateway üzerinde sade kimlik doğrulama uç noktaları (/api/auth/login, /api/auth/me)
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private record DemoUser(String username, String password, String role, Long memberId) {
    }

    public record LoginRequest(String username, String password) {
    }

    public record LoginResponse(
            String token,
            String tokenType,
            long expiresIn,
            String username,
            String role,
            Long memberId
    ) {
    }

    private final JwtService jwtService;
    private final Map<String, DemoUser> demoUsers;

    public AuthController(
            JwtService jwtService,
            @Value("${security.demo-users.admin-password}") String adminPassword,
            @Value("${security.demo-users.librarian-password}") String librarianPassword,
            @Value("${security.demo-users.member1-password}") String member1Password,
            @Value("${security.demo-users.member2-password}") String member2Password) {
        this.jwtService = jwtService;
        this.demoUsers = Map.of(
                "admin", new DemoUser("admin", adminPassword, "ADMIN", null),
                "librarian", new DemoUser("librarian", librarianPassword, "LIBRARIAN", null),
                "member1", new DemoUser("member1", member1Password, "MEMBER", 1L),
                "member2", new DemoUser("member2", member2Password, "MEMBER", 2L)
        );
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody(required = false) LoginRequest request,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (request == null || request.username() == null || request.password() == null) {
            return unauthorized("Kullanıcı adı ve şifre zorunludur!", correlationId);
        }

        DemoUser user = demoUsers.get(request.username().trim());
        if (user == null || !matchesPassword(request.password(), user.password())) {
            return unauthorized("Kullanıcı adı veya şifre hatalı!", correlationId);
        }

        String token = jwtService.generateToken(user.username(), user.role(), user.memberId());
        return ResponseEntity.ok(new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.username(),
                user.role(),
                user.memberId()
        ));
    }

    private boolean matchesPassword(String incoming, String expected) {
        if (incoming == null || expected == null || expected.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                incoming.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/me")
    public ResponseEntity<?> currentUser(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return unauthorized("Geçerli bir Bearer token gönderilmelidir!", correlationId);
        }

        try {
            String token = authHeader.substring(7).trim();
            JwtUser user = jwtService.parseAndValidate(token);
            return ResponseEntity.ok(user);
        } catch (InvalidTokenException ex) {
            return unauthorized(ex.getMessage(), correlationId);
        }
    }

    private ResponseEntity<Map<String, Object>> unauthorized(String message, String correlationId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.UNAUTHORIZED.value());
        body.put("error", HttpStatus.UNAUTHORIZED.getReasonPhrase());
        body.put("message", message);
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("correlationId", correlationId);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }
}
