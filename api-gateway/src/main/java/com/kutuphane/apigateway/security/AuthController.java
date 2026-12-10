package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

// API Gateway üzerinde kimlik doğrulama, kayıt ve refresh token uç noktaları
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(String username, String password) {
    }

    public record RegisterRequest(String username, String password, String name, String email, String phone) {
    }

    public record RefreshRequest(String refreshToken) {
    }

    public record LoginResponse(
            String token,
            String refreshToken,
            String tokenType,
            long expiresIn,
            String username,
            String role,
            Long memberId
    ) {
    }

    private final JwtService jwtService;
    private final GatewayAuthClient authClient;

    public AuthController(JwtService jwtService, GatewayAuthClient authClient) {
        this.jwtService = jwtService;
        this.authClient = authClient;
    }

    @PostMapping("/login")
    public Mono<ResponseEntity<?>> login(
            @RequestBody(required = false) LoginRequest request,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (request == null || request.username() == null || request.username().isBlank()
                || request.password() == null || request.password().isBlank()) {
            return Mono.just(errorResponse(HttpStatus.UNAUTHORIZED, "Kullanıcı adı ve şifre zorunludur!", correlationId));
        }

        return authClient.verifyCredentials(request.username().trim(), request.password(), correlationId)
                .<ResponseEntity<?>>map(user -> ResponseEntity.ok(buildLoginResponse(user)))
                .onErrorResume(GatewayAuthClient.AuthBackendException.class,
                        ex -> Mono.just(errorResponse(ex.getStatus(), ex.getMessage(), correlationId)));
    }

    @PostMapping("/register")
    public Mono<ResponseEntity<?>> register(
            @RequestBody(required = false) RegisterRequest request,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (request == null || isBlank(request.username()) || isBlank(request.password())
                || isBlank(request.name()) || isBlank(request.email()) || isBlank(request.phone())) {
            return Mono.just(errorResponse(HttpStatus.BAD_REQUEST, "Tüm kayıt alanları zorunludur!", correlationId));
        }

        GatewayAuthClient.RegisterPayload payload = new GatewayAuthClient.RegisterPayload(
                request.username().trim(),
                request.password(),
                request.name().trim(),
                request.email().trim(),
                request.phone().trim()
        );

        return authClient.registerMember(payload, correlationId)
                .<ResponseEntity<?>>map(user -> ResponseEntity.status(HttpStatus.CREATED).body(buildLoginResponse(user)))
                .onErrorResume(GatewayAuthClient.AuthBackendException.class,
                        ex -> Mono.just(errorResponse(ex.getStatus(), ex.getMessage(), correlationId)));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            @RequestBody(required = false) RefreshRequest request,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (request == null || isBlank(request.refreshToken())) {
            return errorResponse(HttpStatus.UNAUTHORIZED, "Refresh token zorunludur!", correlationId);
        }

        try {
            JwtUser user = jwtService.parseAndValidateRefreshToken(request.refreshToken().trim());
            return ResponseEntity.ok(buildLoginResponse(user));
        } catch (InvalidTokenException ex) {
            return errorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage(), correlationId);
        }
    }

    @GetMapping("/me")
    public ResponseEntity<?> currentUser(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader,
            @RequestHeader(value = CorrelationIdWebFilter.CORRELATION_ID_HEADER, required = false) String correlationId) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return errorResponse(HttpStatus.UNAUTHORIZED, "Geçerli bir Bearer token gönderilmelidir!", correlationId);
        }

        try {
            String token = authHeader.substring(7).trim();
            JwtUser user = jwtService.parseAndValidate(token);
            return ResponseEntity.ok(user);
        } catch (InvalidTokenException ex) {
            return errorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage(), correlationId);
        }
    }

    private LoginResponse buildLoginResponse(JwtUser user) {
        String accessToken = jwtService.generateToken(user.username(), user.role(), user.memberId());
        String refreshToken = jwtService.generateRefreshToken(user.username(), user.role(), user.memberId());
        return new LoginResponse(
                accessToken,
                refreshToken,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.username(),
                user.role(),
                user.memberId()
        );
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private ResponseEntity<Map<String, Object>> errorResponse(
            HttpStatusCode statusCode, String message, String correlationId) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String reason = status != null ? status.getReasonPhrase() : "Error";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", statusCode.value());
        body.put("error", reason);
        body.put("message", message);
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("correlationId", correlationId);
        return ResponseEntity.status(statusCode).body(body);
    }
}
