package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitWebFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void authEndpoint_whenLimitExceeded_shouldReturn429WithRetryAfterAndCorrelationId() {
        RateLimitWebFilter filter = new RateLimitWebFilter(objectMapper, 2, 10);
        WebFilterChain chain = exchange -> {
            exchange.getResponse().setStatusCode(HttpStatus.OK);
            return Mono.empty();
        };

        for (int i = 0; i < 2; i++) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/auth/login")
                            .remoteAddress(new InetSocketAddress("10.0.0.5", 12345))
                            .build());
            filter.filter(exchange, chain).block();
            assertEquals(HttpStatus.OK, exchange.getResponse().getStatusCode());
        }

        MockServerWebExchange thirdExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login")
                        .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, "corr-rate-1")
                        .remoteAddress(new InetSocketAddress("10.0.0.5", 12345))
                        .build());
        filter.filter(thirdExchange, chain).block();

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, thirdExchange.getResponse().getStatusCode());
        assertNotNull(thirdExchange.getResponse().getHeaders().getFirst("Retry-After"));
        String body = thirdExchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("corr-rate-1"));
        assertTrue(body.contains("429"));
    }

    @Test
    void differentIps_shouldHaveIndependentBuckets() {
        RateLimitWebFilter filter = new RateLimitWebFilter(objectMapper, 1, 10);
        WebFilterChain chain = exchange -> {
            exchange.getResponse().setStatusCode(HttpStatus.OK);
            return Mono.empty();
        };

        MockServerWebExchange ip1 = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/register")
                        .remoteAddress(new InetSocketAddress("10.0.0.1", 1000))
                        .build());
        filter.filter(ip1, chain).block();
        assertEquals(HttpStatus.OK, ip1.getResponse().getStatusCode());

        MockServerWebExchange ip2 = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/register")
                        .remoteAddress(new InetSocketAddress("10.0.0.2", 1000))
                        .build());
        filter.filter(ip2, chain).block();
        assertEquals(HttpStatus.OK, ip2.getResponse().getStatusCode());
    }
}
