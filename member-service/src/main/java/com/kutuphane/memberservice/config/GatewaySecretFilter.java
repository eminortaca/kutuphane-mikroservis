package com.kutuphane.memberservice.config;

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

// /api/** isteklerinin API Gateway (X-Gateway-Secret) veya yetkili bir iç servis (X-Internal-Secret)
// tarafından gönderildiğini doğrular.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class GatewaySecretFilter extends OncePerRequestFilter {

    public static final String GATEWAY_SECRET_HEADER = "X-Gateway-Secret";
    public static final String INTERNAL_SECRET_HEADER = "X-Internal-Secret";
    private static final String DEFAULT_GATEWAY_SECRET = "kutuphane-gateway-secret-2026";
    private static final String DEFAULT_INTERNAL_SECRET = "kutuphane-internal-secret-2026";

    private final String gatewaySecret;
    private final String internalSecret;

    public GatewaySecretFilter(
            @Value("${security.gateway.secret:" + DEFAULT_GATEWAY_SECRET + "}") String gatewaySecret,
            @Value("${internal.api.secret:" + DEFAULT_INTERNAL_SECRET + "}") String internalSecret) {
        this.gatewaySecret = gatewaySecret;
        this.internalSecret = internalSecret;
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

        String incomingGatewaySecret = request.getHeader(GATEWAY_SECRET_HEADER);
        String incomingInternalSecret = request.getHeader(INTERNAL_SECRET_HEADER);
        if (!matchesSecret(incomingGatewaySecret, gatewaySecret)
                && !matchesSecret(incomingInternalSecret, internalSecret)) {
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
