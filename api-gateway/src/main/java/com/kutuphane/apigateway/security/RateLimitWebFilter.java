package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

// API Gateway üzerinde IP bazlı hız sınırlaması (Rate Limiting) uygular.
// Özellikle /api/auth/login ve /api/auth/register uçlarını brute-force denemelerine karşı korur.
@Component
public class RateLimitWebFilter implements WebFilter, Ordered {

    private static final long WINDOW_SECONDS = 60L;

    private static final class WindowCounter {
        volatile long windowStartEpochSecond;
        final AtomicInteger count = new AtomicInteger(0);

        WindowCounter(long windowStartEpochSecond) {
            this.windowStartEpochSecond = windowStartEpochSecond;
        }
    }

    private final ObjectMapper objectMapper;
    private final int authPerMinute;
    private final int apiPerMinute;
    private final ConcurrentHashMap<String, WindowCounter> buckets = new ConcurrentHashMap<>();

    public RateLimitWebFilter(ObjectMapper objectMapper, int authPerMinute, int apiPerMinute) {
        this.objectMapper = objectMapper;
        this.authPerMinute = authPerMinute;
        this.apiPerMinute = apiPerMinute;
    }

    @Autowired
    public RateLimitWebFilter(
            ObjectMapper objectMapper,
            @Value("${security.rate-limit.auth-per-minute:10}") int authPerMinute,
            @Value("${security.rate-limit.api-per-minute:120}") int apiPerMinute,
            @Value("${security.rate-limit.enabled:true}") boolean enabled) {
        this.objectMapper = objectMapper;
        this.authPerMinute = enabled ? authPerMinute : Integer.MAX_VALUE;
        this.apiPerMinute = enabled ? apiPerMinute : Integer.MAX_VALUE;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();
        if (HttpMethod.OPTIONS.equals(request.getMethod())
                || path.startsWith("/actuator")
                || !path.startsWith("/api")) {
            return chain.filter(exchange);
        }

        boolean isAuthEndpoint = path.equals("/api/auth/login") || path.equals("/api/auth/register");
        int limit = isAuthEndpoint ? authPerMinute : apiPerMinute;
        String bucketKey = (isAuthEndpoint ? "auth:" : "api:") + resolveClientIp(request);

        long now = Instant.now().getEpochSecond();
        WindowCounter counter = buckets.computeIfAbsent(bucketKey, k -> new WindowCounter(now));

        int currentCount;
        long retryAfterSeconds;
        synchronized (counter) {
            if (now - counter.windowStartEpochSecond >= WINDOW_SECONDS) {
                counter.windowStartEpochSecond = now;
                counter.count.set(0);
            }
            currentCount = counter.count.incrementAndGet();
            retryAfterSeconds = Math.max(1L, WINDOW_SECONDS - (now - counter.windowStartEpochSecond));
        }

        if (currentCount > limit) {
            return writeTooManyRequests(exchange, retryAfterSeconds, isAuthEndpoint);
        }

        return chain.filter(exchange);
    }

    private String resolveClientIp(ServerHttpRequest request) {
        String forwardedFor = request.getHeaders().getFirst("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress != null && remoteAddress.getAddress() != null) {
            return remoteAddress.getAddress().getHostAddress();
        }
        return "unknown";
    }

    private Mono<Void> writeTooManyRequests(ServerWebExchange exchange, long retryAfterSeconds, boolean isAuthEndpoint) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));

        String correlationId = response.getHeaders().getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        }

        String message = isAuthEndpoint
                ? "Çok fazla giriş/kayıt denemesi yaptınız. Lütfen " + retryAfterSeconds + " saniye sonra tekrar deneyin."
                : "İstek hız sınırını (rate limit) aştınız. Lütfen " + retryAfterSeconds + " saniye sonra tekrar deneyin.";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase());
        body.put("message", message);
        body.put("timestamp", LocalDateTime.now().toString());
        body.put("correlationId", correlationId);

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (Exception ex) {
            bytes = ("{\"status\":429,\"message\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
