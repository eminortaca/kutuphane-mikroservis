package com.kutuphane.memberservice.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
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

    private final String gatewaySecret;
    private final String internalSecret;

    public GatewaySecretFilter(
            @Value("${security.gateway.secret}") String gatewaySecret,
            @Value("${internal.api.secret}") String internalSecret) {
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
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        String correlationIdJson = correlationId == null ? "null" : "\"" + escapeJson(correlationId) + "\"";
        String body = "{\"status\":403,\"error\":\"Forbidden\","
                + "\"message\":\"Doğrudan servis erişimi yasaktır; istekler API Gateway üzerinden yapılmalıdır!\","
                + "\"timestamp\":\"" + LocalDateTime.now() + "\","
                + "\"correlationId\":" + correlationIdJson + "}";
        response.getWriter().write(body);
    }

    private String escapeJson(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
