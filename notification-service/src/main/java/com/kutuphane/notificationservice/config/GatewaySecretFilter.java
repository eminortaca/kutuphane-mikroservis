package com.kutuphane.notificationservice.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;

// Dışarıdan gelen /api/** isteklerinin API Gateway üzerinden geçtiğini X-Gateway-Secret başlığı ile doğrular.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class GatewaySecretFilter extends OncePerRequestFilter {

    public static final String GATEWAY_SECRET_HEADER = "X-Gateway-Secret";
    private static final String DEFAULT_GATEWAY_SECRET = "kutuphane-gateway-secret-2026";

    private final String gatewaySecret;

    public GatewaySecretFilter(
            @Value("${security.gateway.secret:" + DEFAULT_GATEWAY_SECRET + "}") String gatewaySecret) {
        this.gatewaySecret = gatewaySecret;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!requiresGatewaySecret(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        String incomingSecret = request.getHeader(GATEWAY_SECRET_HEADER);
        if (!matchesSecret(incomingSecret, gatewaySecret)) {
            writeForbidden(response);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean requiresGatewaySecret(String path) {
        return path != null && (path.equals("/api") || path.startsWith("/api/"));
    }

    private boolean matchesSecret(String incoming, String expected) {
        if (incoming == null || expected == null) {
            return false;
        }
        return MessageDigest.isEqual(
                incoming.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }

    private void writeForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType("application/json;charset=UTF-8");
        String body = "{\"status\":403,\"error\":\"Forbidden\","
                + "\"message\":\"Doğrudan servis erişimi yasaktır; istekler API Gateway üzerinden yapılmalıdır!\","
                + "\"timestamp\":\"" + LocalDateTime.now() + "\"}";
        response.getWriter().write(body);
    }
}
