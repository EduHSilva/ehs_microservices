package com.edu.silva.payments.client;

import com.edu.silva.payments.domain.dtos.BudgetPaymentCallbackRequest;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpBudgetsClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> requestMethod = new AtomicReference<>();
    private final AtomicReference<String> requestPath = new AtomicReference<>();
    private final AtomicReference<String> requestToken = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        status.set(200);
        calls.set(0);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            requestMethod.set(exchange.getRequestMethod());
            requestPath.set(exchange.getRequestURI().getPath());
            requestToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"message\":\"Payment status updated\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void shouldPostPaymentStatusCallbackWithInternalToken() throws Exception {
        HttpBudgetsClient client = new HttpBudgetsClient(
                objectMapper, baseUrl() + "/", "internal-token");
        UUID budgetId = UUID.randomUUID();

        client.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                budgetId, "plink_123", "PAID", "2026-01-10T12:00:00Z"));

        assertThat(calls.get()).isEqualTo(1);
        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestPath.get()).isEqualTo("/internal/budgets/payment-status");
        assertThat(requestToken.get()).isEqualTo("internal-token");
        JsonNode body = objectMapper.readTree(requestBody.get());
        assertThat(body.get("budgetId").asText()).isEqualTo(budgetId.toString());
        assertThat(body.get("paymentLinkId").asText()).isEqualTo("plink_123");
        assertThat(body.get("paymentStatus").asText()).isEqualTo("PAID");
        assertThat(body.get("paidAt").asText()).isEqualTo("2026-01-10T12:00:00Z");
    }

    @Test
    void shouldFailCallbackOnNonSuccessStatus() {
        status.set(500);
        HttpBudgetsClient client = new HttpBudgetsClient(objectMapper, baseUrl(), "internal-token");

        assertThatThrownBy(() -> client.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                UUID.randomUUID(), "plink_123", "PAID", "2026-01-10T12:00:00Z")))
                .isInstanceOf(PaymentExceptions.BudgetCallbackException.class);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void shouldFailClosedWhenInternalTokenIsBlank() {
        HttpBudgetsClient client = new HttpBudgetsClient(objectMapper, baseUrl(), "  ");

        assertThatThrownBy(() -> client.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                UUID.randomUUID(), "plink_123", "PAID", "2026-01-10T12:00:00Z")))
                .isInstanceOf(PaymentExceptions.BudgetCallbackException.class);
        assertThat(calls.get()).isZero();
    }

    @Test
    void shouldFailCallbackOnCommunicationError() {
        String url = baseUrl();
        server.stop(0);
        server = null;
        HttpBudgetsClient client = new HttpBudgetsClient(objectMapper, url, "internal-token");

        assertThatThrownBy(() -> client.notifyPaymentStatus(new BudgetPaymentCallbackRequest(
                UUID.randomUUID(), "plink_123", "PAID", "2026-01-10T12:00:00Z")))
                .isInstanceOf(PaymentExceptions.BudgetCallbackException.class);
    }
}
