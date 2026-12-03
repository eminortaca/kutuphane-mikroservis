package com.kutuphane.bookservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class GatewaySecretFilterTest {

    private final GatewaySecretFilter filter = new GatewaySecretFilter("test-gateway-secret");

    @Test
    void apiRequestWithoutSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/books");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void apiRequestWithInvalidSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/books");
        request.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "wrong-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void apiRequestWithValidSecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/books");
        request.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "test-gateway-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.OK.value(), response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void actuatorAndInternalEndpoints_withoutGatewaySecret_shouldNotBeBlockedByGatewayFilter() throws Exception {
        MockHttpServletRequest actuatorRequest = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse actuatorResponse = new MockHttpServletResponse();
        MockFilterChain actuatorChain = new MockFilterChain();
        filter.doFilter(actuatorRequest, actuatorResponse, actuatorChain);
        assertNotNull(actuatorChain.getRequest());

        MockHttpServletRequest internalRequest = new MockHttpServletRequest("PUT", "/internal/books/1/decrease-stock");
        MockHttpServletResponse internalResponse = new MockHttpServletResponse();
        MockFilterChain internalChain = new MockFilterChain();
        filter.doFilter(internalRequest, internalResponse, internalChain);
        assertNotNull(internalChain.getRequest());
    }
}
