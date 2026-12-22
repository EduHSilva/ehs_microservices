package com.edu.silva.budgets.client;

import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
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

@Component
public class HttpPaymentsClient implements PaymentsClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);
    private static final String DEFAULT_BASE_URL = "http://localhost:8282";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String internalToken;

    public HttpPaymentsClient(
            ObjectMapper objectMapper,
            @Value("${budgets.payments-service-url:}") String baseUrl,
            @Value("${budgets.internal-token:}") String internalToken
    ) {
        this.objectMapper = objectMapper;
        this.baseUrl = normalizeBaseUrl(baseUrl);
        this.internalToken = internalToken;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public PaymentLinkResult createPaymentLink(CreatePaymentLinkCommand command) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new CustomExceptions.PaymentIntegrationException(
                    503, "Serviço de pagamentos indisponível");
        }
        try {
            String body = objectMapper.writeValueAsString(command);
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(baseUrl + "/internal/payment-links"))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 503) {
                throw new CustomExceptions.PaymentIntegrationException(
                        503, "Serviço de pagamentos indisponível");
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new CustomExceptions.PaymentIntegrationException(
                        502, "Falha ao gerar link de pagamento");
            }

            JsonNode root = objectMapper.readTree(response.body());
            String stripePaymentLinkId = text(root, "stripePaymentLinkId");
            String url = text(root, "url");
            if (stripePaymentLinkId == null || url == null) {
                throw new CustomExceptions.PaymentIntegrationException(
                        502, "Resposta inválida do serviço de pagamentos");
            }
            Long amountCents = root.hasNonNull("amountCents") && root.get("amountCents").isNumber()
                    ? root.get("amountCents").asLong() : command.amountCents();

            return new PaymentLinkResult(
                    text(root, "id"),
                    stripePaymentLinkId,
                    url,
                    amountCents,
                    text(root, "status")
            );
        } catch (CustomExceptions.PaymentIntegrationException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CustomExceptions.PaymentIntegrationException(
                    503, "Serviço de pagamentos indisponível");
        } catch (IOException | IllegalArgumentException e) {
            throw new CustomExceptions.PaymentIntegrationException(
                    503, "Serviço de pagamentos indisponível");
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
