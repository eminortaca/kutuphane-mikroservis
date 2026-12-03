package com.kutuphane.memberservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class GatewaySecretFilterTest {

    private final GatewaySecretFilter filter = new GatewaySecretFilter("test-gateway-secret", "test-internal-secret");

    @Test
    void apiRequestWithoutSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/members/1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.FORBIDDEN.value(), response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    void apiRequestWithInvalidGatewayOrInternalSecret_shouldReturn403() throws Exception {
        MockHttpServletRequest badGateway = new MockHttpServletRequest("GET", "/api/members/1");
        badGateway.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "wrong-gateway");
        MockHttpServletResponse badGatewayResp = new MockHttpServletResponse();
        MockFilterChain badGatewayChain = new MockFilterChain();
        filter.doFilter(badGateway, badGatewayResp, badGatewayChain);
        assertEquals(HttpStatus.FORBIDDEN.value(), badGatewayResp.getStatus());
        assertNull(badGatewayChain.getRequest());

        MockHttpServletRequest badInternal = new MockHttpServletRequest("GET", "/api/members/1");
        badInternal.addHeader(GatewaySecretFilter.INTERNAL_SECRET_HEADER, "wrong-internal");
        MockHttpServletResponse badInternalResp = new MockHttpServletResponse();
        MockFilterChain badInternalChain = new MockFilterChain();
        filter.doFilter(badInternal, badInternalResp, badInternalChain);
        assertEquals(HttpStatus.FORBIDDEN.value(), badInternalResp.getStatus());
        assertNull(badInternalChain.getRequest());
    }

    @Test
    void apiRequestWithValidGatewaySecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/members");
        request.addHeader(GatewaySecretFilter.GATEWAY_SECRET_HEADER, "test-gateway-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.OK.value(), response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void apiRequestWithValidInternalSecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/members/1");
        request.addHeader(GatewaySecretFilter.INTERNAL_SECRET_HEADER, "test-internal-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(HttpStatus.OK.value(), response.getStatus());
        assertNotNull(chain.getRequest());
    }

    @Test
    void actuatorEndpoint_withoutSecret_shouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
    }
}
