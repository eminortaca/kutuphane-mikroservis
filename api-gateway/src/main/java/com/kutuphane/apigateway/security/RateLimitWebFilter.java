package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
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
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

// API Gateway üzerinde IP bazlı dağıtık hız sınırlaması (Rate Limiting) uygular.
// Öncelikli olarak Redis (atomik Lua scripti) kullanır; Redis erişilemezse bellek-içi sayaca düşer.
@Component
public class RateLimitWebFilter implements WebFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RateLimitWebFilter.class);
    private static final long WINDOW_SECONDS = 60L;
    private static final Duration REDIS_TIMEOUT = Duration.ofMillis(500);
    private static final String REDIS_KEY_PREFIX = "kutuphane:ratelimit:";

    private static final DefaultRedisScript<String> RATE_LIMIT_SCRIPT = createRateLimitScript();

    private static DefaultRedisScript<String> createRateLimitScript() {
        DefaultRedisScript<String> script = new DefaultRedisScript<>();
        script.setScriptText("""
                local current = redis.call('INCR', KEYS[1])
                if current == 1 then
                    redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
                end
                local ttl = redis.call('TTL', KEYS[1])
                if ttl < 0 then
                    redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
                    ttl = tonumber(ARGV[1])
                end
                return tostring(current) .. ':' .. tostring(ttl)
                """);
        script.setResultType(String.class);
        return script;
    }

    private static final class WindowCounter {
        volatile long windowStartEpochSecond;
        final AtomicInteger count = new AtomicInteger(0);

        WindowCounter(long windowStartEpochSecond) {
            this.windowStartEpochSecond = windowStartEpochSecond;
        }
    }

    private record RateLimitDecision(boolean allowed, long retryAfterSeconds) {
    }

    private final ObjectMapper objectMapper;
    private final int authPerMinute;
    private final int apiPerMinute;
    private final boolean enabled;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final boolean redisEnabled;
    private final ConcurrentHashMap<String, WindowCounter> buckets = new ConcurrentHashMap<>();

    public RateLimitWebFilter(ObjectMapper objectMapper, int authPerMinute, int apiPerMinute) {
        this.objectMapper = objectMapper;
        this.authPerMinute = authPerMinute;
        this.apiPerMinute = apiPerMinute;
        this.enabled = true;
        this.redisTemplate = null;
        this.redisEnabled = false;
    }

    public RateLimitWebFilter(
            ObjectMapper objectMapper,
            int authPerMinute,
            int apiPerMinute,
            ReactiveStringRedisTemplate redisTemplate) {
        this.objectMapper = objectMapper;
        this.authPerMinute = authPerMinute;
        this.apiPerMinute = apiPerMinute;
        this.enabled = true;
        this.redisTemplate = redisTemplate;
        this.redisEnabled = redisTemplate != null;
    }

    @Autowired
    public RateLimitWebFilter(
            ObjectMapper objectMapper,
            ObjectProvider<ReactiveStringRedisTemplate> redisTemplateProvider,
            @Value("${security.rate-limit.auth-per-minute:10}") int authPerMinute,
            @Value("${security.rate-limit.api-per-minute:120}") int apiPerMinute,
            @Value("${security.rate-limit.enabled:true}") boolean enabled,
            @Value("${security.rate-limit.redis-enabled:true}") boolean redisEnabled) {
        this.objectMapper = objectMapper;
        this.authPerMinute = enabled ? authPerMinute : Integer.MAX_VALUE;
        this.apiPerMinute = enabled ? apiPerMinute : Integer.MAX_VALUE;
        this.enabled = enabled;
        this.redisTemplate = redisTemplateProvider.getIfAvailable();
        this.redisEnabled = redisEnabled && this.redisTemplate != null;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 5;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!enabled) {
            return chain.filter(exchange);
        }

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

        if (redisEnabled && redisTemplate != null) {
            String redisKey = REDIS_KEY_PREFIX + bucketKey;
            return redisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(redisKey), List.of(String.valueOf(WINDOW_SECONDS)))
                    .next()
                    .timeout(REDIS_TIMEOUT)
                    .map(result -> parseRedisDecision(result, limit))
                    .switchIfEmpty(Mono.fromSupplier(() -> evaluateInMemory(bucketKey, limit)))
                    .onErrorResume(ex -> {
                        log.warn("Redis rate limit kontrolü başarısız, bellek-içi sayaca geçiliyor: key={}, sebep={}",
                                redisKey, ex.getMessage());
                        return Mono.just(evaluateInMemory(bucketKey, limit));
                    })
                    .flatMap(decision -> decision.allowed()
                            ? chain.filter(exchange)
                            : writeTooManyRequests(exchange, decision.retryAfterSeconds(), isAuthEndpoint));
        }

        RateLimitDecision decision = evaluateInMemory(bucketKey, limit);
        if (!decision.allowed()) {
            return writeTooManyRequests(exchange, decision.retryAfterSeconds(), isAuthEndpoint);
        }
        return chain.filter(exchange);
    }

    private RateLimitDecision parseRedisDecision(String rawResult, int limit) {
        if (rawResult == null || !rawResult.contains(":")) {
            return new RateLimitDecision(true, WINDOW_SECONDS);
        }
        String[] parts = rawResult.split(":", 2);
        long count = Long.parseLong(parts[0]);
        long ttl = Math.max(1L, Long.parseLong(parts[1]));
        return new RateLimitDecision(count <= limit, ttl);
    }

    private RateLimitDecision evaluateInMemory(String bucketKey, int limit) {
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

        return new RateLimitDecision(currentCount <= limit, retryAfterSeconds);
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
