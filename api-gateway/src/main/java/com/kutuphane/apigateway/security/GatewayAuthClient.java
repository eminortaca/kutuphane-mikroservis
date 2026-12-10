package com.kutuphane.apigateway.security;

import com.kutuphane.apigateway.config.CorrelationIdWebFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Map;

// API Gateway üzerinden gelen giriş ve kayıt isteklerini Eureka'daki member-service'e iletir.
@Service
public class GatewayAuthClient {

    public static class AuthBackendException extends RuntimeException {
        private final HttpStatusCode status;

        public AuthBackendException(HttpStatusCode status, String message) {
            super(message);
            this.status = status;
        }

        public HttpStatusCode getStatus() {
            return status;
        }
    }

    public record RegisterPayload(String username, String password, String name, String email, String phone) {
    }

    private final WebClient webClient;
    private final String internalSecret;

    public GatewayAuthClient(
            WebClient.Builder webClientBuilder,
            @Value("${security.internal-secret}") String internalSecret) {
        this.webClient = webClientBuilder.baseUrl("http://member-service").build();
        this.internalSecret = internalSecret;
    }

    public Mono<JwtUser> verifyCredentials(String username, String password, String correlationId) {
        return postToMemberService(
                "/internal/auth/verify",
                Map.of("username", username, "password", password),
                correlationId);
    }

    public Mono<JwtUser> registerMember(RegisterPayload payload, String correlationId) {
        return postToMemberService("/internal/auth/register", payload, correlationId);
    }

    private Mono<JwtUser> postToMemberService(String uri, Object body, String correlationId) {
        WebClient.RequestBodySpec spec = webClient.post()
                .uri(uri)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Internal-Secret", internalSecret);

        if (correlationId != null && !correlationId.isBlank()) {
            spec = spec.header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, correlationId);
        }

        return spec.bodyValue(body)
                .exchangeToMono(response -> {
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(JwtUser.class);
                    }
                    return response.bodyToMono(Map.class)
                            .defaultIfEmpty(Map.of())
                            .flatMap(errBody -> {
                                Object msgObj = errBody.get("message");
                                String msg = (msgObj != null && !msgObj.toString().isBlank())
                                        ? msgObj.toString()
                                        : "Kimlik doğrulama işlemi başarısız oldu!";
                                return Mono.error(new AuthBackendException(response.statusCode(), msg));
                            });
                })
                .onErrorMap(
                        ex -> !(ex instanceof AuthBackendException),
                        ex -> new AuthBackendException(
                                HttpStatus.SERVICE_UNAVAILABLE,
                                "Üye kimlik doğrulama servisine şu an ulaşılamıyor, lütfen tekrar deneyin."));
    }
}
