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

            int statusCode = response.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                throw errorFor(statusCode, response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            String stripePaymentLinkId = text(root, "stripePaymentLinkId");
            String url = text(root, "url");
            if (stripePaymentLinkId == null || url == null) {
                throw new CustomExceptions.PaymentIntegrationException(
                        502, "Resposta inválida do serviço de pagamentos");
            }
            Long amountCents = longValue(root, "amountCents");
            if (amountCents == null) {
                amountCents = command.amountCents();
            }
            Long baseAmountCents = longValue(root, "baseAmountCents");
            if (baseAmountCents == null) {
                baseAmountCents = command.amountCents();
            }
            Long feeAmountCents = longValue(root, "feeAmountCents");
            if (feeAmountCents == null) {
                feeAmountCents = Math.max(0L, amountCents - baseAmountCents);
            }

            return new PaymentLinkResult(
                    text(root, "id"),
                    stripePaymentLinkId,
                    url,
                    amountCents,
                    baseAmountCents,
                    feeAmountCents,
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

    private CustomExceptions.PaymentIntegrationException errorFor(int statusCode, String body) {
        String message = messageFrom(body);
        if (statusCode == 409) {
            return new CustomExceptions.PaymentIntegrationException(
                    409, message != null ? message : "Conta de recebimento não configurada");
        }
        if (statusCode == 503) {
            return new CustomExceptions.PaymentIntegrationException(
                    503, "Serviço de pagamentos indisponível");
        }
        return new CustomExceptions.PaymentIntegrationException(
                502, "Falha ao gerar link de pagamento");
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

    private Long longValue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isNumber() ? value.asLong() : null;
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
