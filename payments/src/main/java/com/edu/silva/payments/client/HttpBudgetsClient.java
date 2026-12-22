package com.edu.silva.payments.client;

import com.edu.silva.payments.domain.dtos.BudgetPaymentCallbackRequest;
import com.edu.silva.payments.exceptions.PaymentExceptions;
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
public class HttpBudgetsClient implements BudgetsClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);
    private static final String DEFAULT_BASE_URL = "http://localhost:8383";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String internalToken;

    public HttpBudgetsClient(
            ObjectMapper objectMapper,
            @Value("${payments.budgets-service-url:}") String baseUrl,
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
    public void notifyPaymentStatus(BudgetPaymentCallbackRequest request) {
        if (internalToken == null || internalToken.isBlank()) {
            throw new PaymentExceptions.BudgetCallbackException("Internal token não configurado");
        }
        try {
            String body = objectMapper.writeValueAsString(request);
            HttpRequest httpRequest = HttpRequest.newBuilder(
                            URI.create(baseUrl + "/internal/budgets/payment-status"))
                    .timeout(REQUEST_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .header(INTERNAL_TOKEN_HEADER, internalToken)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new PaymentExceptions.BudgetCallbackException(
                        "Callback para budgets falhou: HTTP " + response.statusCode());
            }
        } catch (PaymentExceptions.BudgetCallbackException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentExceptions.BudgetCallbackException("Callback para budgets interrompido");
        } catch (IOException | IllegalArgumentException e) {
            throw new PaymentExceptions.BudgetCallbackException("Falha de comunicação com budgets");
        }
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
