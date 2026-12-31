package com.edu.silva.shops.client;

import com.edu.silva.shops.infra.exceptions.CustomExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class HttpFinancesClient implements FinancesClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final String USER_ID_HEADER = "X-User-ID";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final String DEFAULT_BASE_URL = "http://localhost:8989";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String internalToken;

    public HttpFinancesClient(
            ObjectMapper objectMapper,
            @Value("${shops.finances-service-url:}") String baseUrl,
            @Value("${shops.internal-token:}") String internalToken
    ) {
        this.objectMapper = objectMapper;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.internalToken = internalToken;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public List<FinanceAccountResult> listOwnedAccounts(UUID userId) {
        JsonNode data = exchange("GET", "/internal/finance/accounts", userId, null);
        List<FinanceAccountResult> accounts = new ArrayList<>();
        if (data != null && data.isArray()) {
            for (JsonNode node : data) {
                FinanceAccountResult account = parseAccount(node);
                if (account != null) {
                    accounts.add(account);
                }
            }
        }
        return accounts;
    }

    @Override
    public List<ExpenseCategoryResult> listExpenseCategories(UUID userId) {
        JsonNode data = exchange("GET", "/internal/finance/expense-categories", userId, null);
        List<ExpenseCategoryResult> categories = new ArrayList<>();
        if (data != null && data.isArray()) {
            for (JsonNode node : data) {
                String id = text(node, "id");
                String title = text(node, "title");
                if (id == null || title == null) {
                    continue;
                }
                UUID categoryId;
                try {
                    categoryId = UUID.fromString(id);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                categories.add(new ExpenseCategoryResult(
                        categoryId, title, text(node, "color"), text(node, "defaultKey")));
            }
        }
        return categories;
    }

    @Override
    public ExpenseTransactionResult upsertExpense(UUID userId, UpsertExpenseCommand command) {
        String body = toJson(java.util.Map.of(
                "accountId", command.accountId(),
                "categoryId", command.categoryId(),
                "value", command.value(),
                "title", command.title(),
                "executionDate", command.executionDate().toString(),
                "importKey", command.importKey(),
                "importSource", command.importSource()
        ));
        JsonNode data = exchange("POST", "/internal/finance/transactions/expense", userId, body);
        String transactionId = text(data, "transactionId");
        if (transactionId == null) {
            throw new CustomExceptions.FinanceIntegrationException(
                    502, "Resposta inválida do serviço financeiro");
        }
        UUID id;
        try {
            id = UUID.fromString(transactionId);
        } catch (IllegalArgumentException e) {
            throw new CustomExceptions.FinanceIntegrationException(
                    502, "Resposta inválida do serviço financeiro");
        }
        return new ExpenseTransactionResult(id, data.path("created").asBoolean(false));
    }

    @Override
    public boolean deleteExpense(UUID userId, String accountId, String importKey) {
        String path = "/internal/finance/transactions/expense?accountId="
                + URLEncoder.encode(accountId, StandardCharsets.UTF_8)
                + "&importKey=" + URLEncoder.encode(importKey, StandardCharsets.UTF_8);
        JsonNode data = exchange("DELETE", path, userId, null);
        return data != null && data.path("deleted").asBoolean(false);
    }

    private JsonNode exchange(String method, String path, UUID userId, String body) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new CustomExceptions.FinanceIntegrationException(
                    503, "Serviço financeiro indisponível");
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .header(USER_ID_HEADER, userId.toString());
            if ("POST".equals(method)) {
                builder.POST(HttpRequest.BodyPublishers.ofString(body == null ? "{}" : body));
            } else if ("DELETE".equals(method)) {
                builder.DELETE();
            } else {
                builder.GET();
            }

            HttpResponse<String> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.ofString());

            int statusCode = response.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw errorFor(statusCode, response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            return root == null ? null : root.get("data");
        } catch (CustomExceptions.FinanceIntegrationException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CustomExceptions.FinanceIntegrationException(
                    503, "Serviço financeiro indisponível");
        } catch (IOException | IllegalArgumentException e) {
            throw new CustomExceptions.FinanceIntegrationException(
                    503, "Serviço financeiro indisponível");
        }
    }

    private CustomExceptions.FinanceIntegrationException errorFor(int statusCode, String body) {
        String message = messageFrom(body);
        if (statusCode == 401 || statusCode == 403) {
            return new CustomExceptions.FinanceIntegrationException(
                    502, "Falha na integração com o Finanças");
        }
        if (statusCode == 402) {
            return new CustomExceptions.FinanceIntegrationException(
                    409, message != null ? message : "Limite do plano do Finanças atingido");
        }
        if (statusCode >= 400 && statusCode < 500) {
            return new CustomExceptions.FinanceIntegrationException(
                    statusCode, message != null ? message : "Requisição inválida ao Finanças");
        }
        return new CustomExceptions.FinanceIntegrationException(
                statusCode == 503 ? 503 : 502, "Serviço financeiro indisponível");
    }

    private String messageFrom(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return text(objectMapper.readTree(body), "message");
        } catch (IOException e) {
            return null;
        }
    }

    private FinanceAccountResult parseAccount(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String id = text(node, "id");
        String name = text(node, "name");
        String type = text(node, "type");
        String currency = text(node, "currency");
        if (id == null || name == null) {
            return null;
        }
        return new FinanceAccountResult(
                id, name, type == null ? "PF" : type, currency == null ? "BRL" : currency);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException e) {
            throw new CustomExceptions.FinanceIntegrationException(
                    500, "Não foi possível preparar a integração com o Finanças");
        }
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || !value.isTextual()) {
            return null;
        }
        String text = value.asText();
        return text.isBlank() ? null : text;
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
