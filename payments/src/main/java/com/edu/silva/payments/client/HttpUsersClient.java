package com.edu.silva.payments.client;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class HttpUsersClient implements UsersClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    private static final String DEFAULT_BASE_URL = "http://localhost:8181";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String internalToken;

    public HttpUsersClient(
            ObjectMapper objectMapper,
            @Value("${payments.users-service-url:}") String baseUrl,
            @Value("${payments.internal-token:}") String internalToken
    ) {
        this.objectMapper = objectMapper;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.internalToken = internalToken;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public Map<UUID, UserProfile> findProfiles(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        if (internalToken == null || internalToken.isBlank()) {
            throw new PaymentExceptions.UsersClientException("Internal token não configurado");
        }
        Set<UUID> uniqueIds = new LinkedHashSet<>();
        for (UUID id : userIds) {
            if (id != null) {
                uniqueIds.add(id);
            }
        }
        if (uniqueIds.isEmpty()) {
            return Map.of();
        }

        StringBuilder csv = new StringBuilder();
        for (UUID id : uniqueIds) {
            if (!csv.isEmpty()) {
                csv.append(',');
            }
            csv.append(id);
        }

        try {
            HttpRequest httpRequest = HttpRequest.newBuilder(
                            URI.create(baseUrl + "/internal/profiles?ids=" + csv))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Accept", "application/json")
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(
                    httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new PaymentExceptions.UsersClientException(
                        "Consulta de perfis em users falhou: HTTP " + response.statusCode());
            }
            return parseResponse(response.body());
        } catch (PaymentExceptions.UsersClientException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentExceptions.UsersClientException("Consulta de perfis em users interrompida");
        } catch (IOException | IllegalArgumentException e) {
            throw new PaymentExceptions.UsersClientException("Falha de comunicação com users");
        }
    }

    private Map<UUID, UserProfile> parseResponse(String body) {
        try {
            JsonNode root = objectMapper.readTree(body == null ? "" : body);
            JsonNode data = root == null ? null : root.get("data");
            if (data == null || !data.isArray()) {
                return Map.of();
            }
            Map<UUID, UserProfile> profiles = new LinkedHashMap<>();
            for (JsonNode node : data) {
                UUID id = parseUuid(node.path("id").asText(null));
                if (id == null) {
                    continue;
                }
                String username = textOrNull(node.get("username"));
                String email = textOrNull(node.get("email"));
                String status = textOrNull(node.get("status"));
                List<String> roles = new ArrayList<>();
                JsonNode rolesNode = node.get("roles");
                if (rolesNode != null && rolesNode.isArray()) {
                    for (JsonNode role : rolesNode) {
                        if (role != null && role.isTextual() && !role.asText().isBlank()) {
                            roles.add(role.asText());
                        }
                    }
                }
                profiles.put(id, new UserProfile(id, username, email,
                        Collections.unmodifiableList(roles), status));
            }
            return Collections.unmodifiableMap(profiles);
        } catch (IOException | RuntimeException e) {
            throw new PaymentExceptions.UsersClientException("Resposta inválida de users");
        }
    }

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String textOrNull(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText(null);
    }

    private String normalizeBaseUrl(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_BASE_URL;
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
