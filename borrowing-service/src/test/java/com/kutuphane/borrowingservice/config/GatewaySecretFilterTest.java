package com.kutuphane.borrowingservice.config;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

class GatewaySecretFilterTest {

    private final GatewaySecretFilter filter = new GatewaySecretFilter("test-gateway-secret");
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void apiRequestWithoutSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/borrowings/1/return");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertNull(chain.getRequest());
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertTrue(json.get("correlationId").isNull());
    }

    @Test
    void apiRequestWithoutSecret_whenCorrelationIdInMdc_shouldReturnEscapedCorrelationIdInJson() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/borrowings/1/return");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        String cid = "cid-\"borrowing\"\\123";

        MDC.put(CorrelationIdFilter.MDC_KEY, cid);
        try {
            filter.doFilter(request, response, chain);
        } finally {
            MDC.remove(CorrelationIdFilter.MDC_KEY);
        }

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertEquals(cid, json.get("correlationId").asString());
    }

    @Test
    void apiRequestWithInvalidSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/reservations");
        request.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "wrong-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertNull(chain.getRequest());
        JsonNode json = objectMapper.readTree(response.getContentAsString());
        assertTrue(json.get("correlationId").isNull());
    }

    @Test
    void apiRequestWithValidSecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", "/api/borrowings/1/return");
        request.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "test-gateway-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.OK.value(), response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void actuatorEndpoint_withoutGatewaySecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
    }
}
