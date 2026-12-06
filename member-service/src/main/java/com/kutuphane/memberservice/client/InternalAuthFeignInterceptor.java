package com.kutuphane.memberservice.client;

import com.kutuphane.memberservice.config.CorrelationIdFilter;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Feign ile Borrowing-Service'e giden isteklere X-Internal-Secret ve X-Correlation-Id başlıklarını ekler.
@Component
public class InternalAuthFeignInterceptor implements RequestInterceptor {

    @Value("${internal.api.secret}")
    private String internalSecret;

    @Override
    public void apply(RequestTemplate template) {
        template.header("X-Internal-Secret", internalSecret);
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId != null && !correlationId.isBlank()) {
            template.header(CorrelationIdFilter.CORRELATION_ID_HEADER, correlationId);
        }
    }
}
