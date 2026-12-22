package com.edu.silva.assistant.client;

import com.edu.silva.assistant.config.AssistantProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Chamadas somente leitura aos endpoints internos do {@code finances}. O usuário
 * viaja em {@code X-User-ID} e o segredo compartilhado em {@code X-Internal-Token};
 * o gateway nunca expõe essas rotas.
 */
@Component
public class FinancesClient {

    private final AssistantProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    public FinancesClient(AssistantProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    public JsonNode snapshot(String userId, String accountId, String month) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("accountId", accountId);
        if (month != null && !month.isBlank()) query.put("month", month);
        return get("/internal/assistant/snapshot", query, userId);
    }

    public JsonNode transactions(String userId, String accountId, LocalDate from, LocalDate to,
                                 String category, int limit) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("accountId", accountId);
        query.put("from", from.toString());
        query.put("to", to.toString());
        if (category != null && !category.isBlank()) query.put("category", category);
        query.put("limit", String.valueOf(limit));
        return get("/internal/assistant/transactions", query, userId);
    }

    public JsonNode reports(String userId, String accountId, int months) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("accountId", accountId);
        query.put("months", String.valueOf(months));
        return get("/internal/assistant/reports", query, userId);
    }

    private JsonNode get(String path, Map<String, String> query, String userId) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url(path, query)))
                    .timeout(Duration.ofSeconds(20))
                    .header("X-User-ID", userId)
                    .header("X-Internal-Token", properties.internalToken() == null ? "" : properties.internalToken())
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new FinancesAccessException("finances access denied");
            }
            if (response.statusCode() >= 400) {
                throw new FinancesUnavailableException(response.statusCode());
            }
            JsonNode data = mapper.readTree(response.body()).path("data");
            if (data.isMissingNode() || data.isNull()) {
                throw new FinancesUnavailableException(response.statusCode());
            }
            return data;
        } catch (FinancesAccessException | FinancesUnavailableException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new FinancesUnavailableException(500);
        } catch (Exception ex) {
            throw new FinancesUnavailableException(500);
        }
    }

    private String url(String path, Map<String, String> query) {
        String base = properties.financesUrl();
        if (base == null || base.isBlank()) base = "http://localhost:8989";
        StringJoiner joiner = new StringJoiner("&");
        query.forEach((key, value) -> joiner.add(
                URLEncoder.encode(key, StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(value, StandardCharsets.UTF_8)));
        String suffix = joiner.length() == 0 ? "" : "?" + joiner;
        return base.replaceAll("/+$", "") + path + suffix;
    }
}
