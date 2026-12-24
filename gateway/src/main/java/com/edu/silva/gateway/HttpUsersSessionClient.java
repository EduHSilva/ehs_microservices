package com.edu.silva.gateway;

import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.UUID;

@Component
public class HttpUsersSessionClient implements UsersSessionClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(3);

    private final WebClient webClient;
    private final String internalToken;
    private final Duration timeout;

    @Autowired
    public HttpUsersSessionClient(
            @Value("${gateway.users-service-url:http://localhost:8181}") String baseUrl,
            @Value("${gateway.internal-token:}") String internalToken,
            @Value("${gateway.users-service-timeout-ms:3000}") long timeoutMs
    ) {
        this(WebClient.builder(), baseUrl, internalToken, timeoutMs);
    }

    HttpUsersSessionClient(
            WebClient.Builder builder,
            String baseUrl,
            String internalToken,
            long timeoutMs
    ) {
        this.internalToken = internalToken;
        this.timeout = Duration.ofMillis(timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT.toMillis());
        this.webClient = builder.clone().baseUrl(normalizeBaseUrl(baseUrl)).build();
    }

    @Override
    public Mono<UserSessionSnapshot> fetch(UUID userId) {
        if (userId == null) {
            return Mono.just(UserSessionSnapshot.NOT_FOUND);
        }
        if (internalToken == null || internalToken.isBlank()) {
            return Mono.error(new IllegalStateException("Internal token não configurado"));
        }
        return webClient.get()
                .uri("/internal/sessions/{id}", userId)
                .header(INTERNAL_TOKEN_HEADER, internalToken)
                .accept(MediaType.APPLICATION_JSON)
                .exchangeToMono(response -> {
                    if (response.statusCode().value() == 404) {
                        return response.releaseBody().thenReturn(UserSessionSnapshot.NOT_FOUND);
                    }
                    if (!response.statusCode().is2xxSuccessful()) {
                        return response.releaseBody()
                                .then(Mono.error(new IllegalStateException(
                                        "Falha ao consultar sessão: HTTP "
                                                + response.statusCode().value())));
                    }
                    return response.bodyToMono(JsonNode.class).map(this::parse);
                })
                .timeout(timeout);
    }

    private UserSessionSnapshot parse(JsonNode body) {
        JsonNode data = body == null ? null : body.get("data");
        if (data == null || !data.isObject()) {
            throw new IllegalStateException("Resposta inválida do users");
        }
        JsonNode status = data.get("status");
        JsonNode tokenVersion = data.get("tokenVersion");
        if (status == null || !status.isTextual() || status.asText().isBlank()
                || tokenVersion == null || !tokenVersion.canConvertToInt()) {
            throw new IllegalStateException("Resposta inválida do users");
        }
        return new UserSessionSnapshot(status.asText(), tokenVersion.asInt());
    }

    private String normalizeBaseUrl(String value) {
        if (value == null || value.isBlank()) {
            return "http://localhost:8181";
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
