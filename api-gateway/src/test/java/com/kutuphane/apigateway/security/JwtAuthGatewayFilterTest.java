package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class JwtAuthGatewayFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final JwtService jwtService = new JwtService(
            "test-gizli-anahtar-en-az-32-karakter-uzunlugunda",
            3600,
            objectMapper);
    private final JwtAuthGatewayFilter filter = new JwtAuthGatewayFilter(jwtService, objectMapper, "test-gateway-secret");

    @Test
    void publicBookGet_withoutToken_shouldPassThroughWithGatewaySecretAndStripSpoofedHeaders() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/books")
                        .header("X-Auth-Role", "ADMIN")
                        .header(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER, "fake-secret")
                        .header(JwtAuthGatewayFilter.INTERNAL_SECRET_HEADER, "fake-internal")
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
        HttpHeaders forwardedHeaders = forwarded.get().getRequest().getHeaders();
        assertEquals("test-gateway-secret", forwardedHeaders.getFirst(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER));
        assertNull(forwardedHeaders.getFirst("X-Auth-Role"));
        assertNull(forwardedHeaders.getFirst(JwtAuthGatewayFilter.INTERNAL_SECRET_HEADER));
    }

    @Test
    void protectedEndpoint_withoutToken_shouldReturn401() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/books").build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void memberCreatingBook_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/books")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void adminCreatingBook_shouldPassAndSetAuthAndGatewayHeaders() {
        String adminToken = jwtService.generateToken("admin", "ADMIN", null);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/books")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .header("X-Auth-Role", "FAKE_ROLE")
                        .header(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER, "fake-secret")
                        .header(JwtAuthGatewayFilter.INTERNAL_SECRET_HEADER, "fake-internal")
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        HttpHeaders forwardedHeaders = forwarded.get().getRequest().getHeaders();
        assertEquals("admin", forwardedHeaders.getFirst("X-Auth-User"));
        assertEquals("ADMIN", forwardedHeaders.getFirst("X-Auth-Role"));
        assertEquals("test-gateway-secret", forwardedHeaders.getFirst(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER));
        assertNull(forwardedHeaders.getFirst(JwtAuthGatewayFilter.INTERNAL_SECRET_HEADER));
    }

    @Test
    void memberBorrowingForDifferentMemberId_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/borrowings?bookId=1&memberId=2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void memberBorrowingForSelf_shouldPassThrough() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/borrowings?bookId=1&memberId=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        HttpHeaders forwardedHeaders = forwarded.get().getRequest().getHeaders();
        assertEquals("member1", forwardedHeaders.getFirst("X-Auth-User"));
        assertEquals("1", forwardedHeaders.getFirst("X-Auth-Member-Id"));
    }

    @Test
    void memberListingAllOrOtherBorrowings_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);

        MockServerWebExchange allExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/borrowings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwardedAll = new AtomicReference<>();
        filter.filter(allExchange, passThroughChain(forwardedAll)).block();
        assertNull(forwardedAll.get());
        assertEquals(HttpStatus.FORBIDDEN, allExchange.getResponse().getStatusCode());

        MockServerWebExchange otherExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/borrowings?memberId=2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwardedOther = new AtomicReference<>();
        filter.filter(otherExchange, passThroughChain(forwardedOther)).block();
        assertNull(forwardedOther.get());
        assertEquals(HttpStatus.FORBIDDEN, otherExchange.getResponse().getStatusCode());
    }

    @Test
    void memberListingOwnBorrowings_shouldPassThrough() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/borrowings?memberId=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void memberListingAllOrOtherNotifications_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);

        MockServerWebExchange allExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwardedAll = new AtomicReference<>();
        filter.filter(allExchange, passThroughChain(forwardedAll)).block();
        assertNull(forwardedAll.get());
        assertEquals(HttpStatus.FORBIDDEN, allExchange.getResponse().getStatusCode());

        MockServerWebExchange otherExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/notifications?memberId=2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwardedOther = new AtomicReference<>();
        filter.filter(otherExchange, passThroughChain(forwardedOther)).block();
        assertNull(forwardedOther.get());
        assertEquals(HttpStatus.FORBIDDEN, otherExchange.getResponse().getStatusCode());
    }

    @Test
    void memberListingOwnNotifications_shouldPassThrough() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/notifications?memberId=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void memberReservingForDifferentMember_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/reservations?bookId=10&memberId=2")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void memberReservingForSelf_shouldPassThrough() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/reservations?bookId=10&memberId=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void memberBorrowingWithCustomDurationDays_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/borrowings?bookId=1&memberId=1&durationDays=3650")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void adminBorrowingWithCustomDurationDays_shouldPassThrough() {
        String adminToken = jwtService.generateToken("admin", "ADMIN", null);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/borrowings?bookId=1&memberId=1&durationDays=30")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void memberPayingLateFee_shouldReturn403() {
        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.put("/api/borrowings/1/pay-fee")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNull(forwarded.get());
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void librarianPayingLateFee_shouldPassThrough() {
        String librarianToken = jwtService.generateToken("librarian", "LIBRARIAN", null);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.put("/api/borrowings/1/pay-fee")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + librarianToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();

        filter.filter(exchange, passThroughChain(forwarded)).block();

        assertNotNull(forwarded.get());
        assertNull(exchange.getResponse().getStatusCode());
    }

    @Test
    void errorResponse_shouldIncludeCorrelationIdFromResponseOrRequestHeader() throws Exception {
        MockServerWebExchange unauthorizedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/books")
                        .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, "cid-req-401")
                        .build());
        filter.filter(unauthorizedExchange, passThroughChain(new AtomicReference<>())).block();

        assertEquals(HttpStatus.UNAUTHORIZED, unauthorizedExchange.getResponse().getStatusCode());
        String unauthorizedBody = unauthorizedExchange.getResponse().getBodyAsString().block();
        JsonNode unauthorizedJson = objectMapper.readTree(unauthorizedBody);
        assertEquals("cid-req-401", unauthorizedJson.get("correlationId").asString());

        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange forbiddenExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/books")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, "cid-req-ignored")
                        .build());
        forbiddenExchange.getResponse().getHeaders().set(CorrelationIdWebFilter.CORRELATION_ID_HEADER, "cid-resp-403");
        filter.filter(forbiddenExchange, passThroughChain(new AtomicReference<>())).block();

        assertEquals(HttpStatus.FORBIDDEN, forbiddenExchange.getResponse().getStatusCode());
        String forbiddenBody = forbiddenExchange.getResponse().getBodyAsString().block();
        JsonNode forbiddenJson = objectMapper.readTree(forbiddenBody);
        assertEquals("cid-resp-403", forbiddenJson.get("correlationId").asString());
    }

    @Test
    void publicAiAskAndStatus_withoutToken_shouldPassThroughWithGatewaySecret() {
        MockServerWebExchange askExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/ai/ask")
                        .header("X-Auth-Role", "ADMIN")
                        .build());
        AtomicReference<ServerWebExchange> askForwarded = new AtomicReference<>();
        filter.filter(askExchange, passThroughChain(askForwarded)).block();

        assertNotNull(askForwarded.get());
        assertEquals("test-gateway-secret", askForwarded.get().getRequest().getHeaders().getFirst(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER));
        assertNull(askForwarded.get().getRequest().getHeaders().getFirst("X-Auth-Role"));

        MockServerWebExchange statusExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/ai/status").build());
        AtomicReference<ServerWebExchange> statusForwarded = new AtomicReference<>();
        filter.filter(statusExchange, passThroughChain(statusForwarded)).block();

        assertNotNull(statusForwarded.get());
        assertEquals("test-gateway-secret", statusForwarded.get().getRequest().getHeaders().getFirst(JwtAuthGatewayFilter.GATEWAY_SECRET_HEADER));
    }

    @Test
    void aiSync_shouldRequireAdminOrLibrarian() {
        MockServerWebExchange unauth = MockServerWebExchange.from(MockServerHttpRequest.post("/api/ai/sync").build());
        filter.filter(unauth, passThroughChain(new AtomicReference<>())).block();
        assertEquals(HttpStatus.UNAUTHORIZED, unauth.getResponse().getStatusCode());

        String memberToken = jwtService.generateToken("member1", "MEMBER", 1L);
        MockServerWebExchange member = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/ai/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + memberToken)
                        .build());
        filter.filter(member, passThroughChain(new AtomicReference<>())).block();
        assertEquals(HttpStatus.FORBIDDEN, member.getResponse().getStatusCode());

        String adminToken = jwtService.generateToken("admin", "ADMIN", null);
        MockServerWebExchange admin = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/ai/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .build());
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        filter.filter(admin, passThroughChain(forwarded)).block();
        assertNotNull(forwarded.get());
    }

    private GatewayFilterChain passThroughChain(AtomicReference<ServerWebExchange> captured) {
        return ex -> {
            captured.set(ex);
            return Mono.empty();
        };
    }
}
