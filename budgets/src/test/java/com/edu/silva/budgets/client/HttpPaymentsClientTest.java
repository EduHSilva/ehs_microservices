package com.edu.silva.budgets.client;

import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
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

class HttpPaymentsClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>();
    private final AtomicReference<String> requestMethod = new AtomicReference<>();
    private final AtomicReference<String> requestPath = new AtomicReference<>();
    private final AtomicReference<String> requestToken = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        status.set(200);
        calls.set(0);
        responseBody.set("""
                {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "budgetId": "22222222-2222-2222-2222-222222222222",
                  "stripePaymentLinkId": "plink_123",
                  "url": "https://checkout.stripe.com/c/pay/plink_123",
                  "amountCents": 2655,
                  "baseAmountCents": 2550,
                  "feeAmountCents": 105,
                  "currency": "BRL",
                  "status": "ACTIVE",
                  "createdAt": "2026-01-10T12:00:00Z"
                }
                """);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            requestMethod.set(exchange.getRequestMethod());
            requestPath.set(exchange.getRequestURI().getPath());
            requestToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = responseBody.get().getBytes(StandardCharsets.UTF_8);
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

    private CreatePaymentLinkCommand command() {
        return new CreatePaymentLinkCommand(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Cliente",
                "cliente@example.com",
                2550L,
                "BRL",
                "Proposta",
                "https://app.example.com/app/budgets/approval/token"
        );
    }

    @Test
    void shouldPostPaymentLinkRequestWithInternalTokenAndParseResponse() throws Exception {
        HttpPaymentsClient client = new HttpPaymentsClient(
                objectMapper, baseUrl() + "/", "internal-token");
        CreatePaymentLinkCommand command = command();

        PaymentLinkResult result = client.createPaymentLink(command);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestPath.get()).isEqualTo("/internal/payment-links");
        assertThat(requestToken.get()).isEqualTo("internal-token");
        JsonNode body = objectMapper.readTree(requestBody.get());
        assertThat(body.get("budgetId").asText()).isEqualTo(command.budgetId().toString());
        assertThat(body.get("userId").asText()).isEqualTo(command.userId().toString());
        assertThat(body.get("approvalToken").asText()).isEqualTo(command.approvalToken().toString());
        assertThat(body.get("clientName").asText()).isEqualTo("Cliente");
        assertThat(body.get("clientEmail").asText()).isEqualTo("cliente@example.com");
        assertThat(body.get("amountCents").asLong()).isEqualTo(2550L);
        assertThat(body.get("currency").asText()).isEqualTo("BRL");
        assertThat(body.get("description").asText()).isEqualTo("Proposta");
        assertThat(body.get("returnUrl").asText())
                .isEqualTo("https://app.example.com/app/budgets/approval/token");

        assertThat(result.id()).isEqualTo("11111111-1111-1111-1111-111111111111");
        assertThat(result.stripePaymentLinkId()).isEqualTo("plink_123");
        assertThat(result.url()).isEqualTo("https://checkout.stripe.com/c/pay/plink_123");
        assertThat(result.amountCents()).isEqualTo(2655L);
        assertThat(result.baseAmountCents()).isEqualTo(2550L);
        assertThat(result.feeAmountCents()).isEqualTo(105L);
        assertThat(result.status()).isEqualTo("ACTIVE");
    }

    @Test
    void shouldMapUnavailableStatus503() {
        status.set(503);
        responseBody.set("{\"message\":\"Stripe não configurado\"}");
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "internal-token");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.PaymentIntegrationException integration =
                            (CustomExceptions.PaymentIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(503);
                    assertThat(integration.getMessage()).doesNotContain("Stripe");
                });
    }

    @Test
    void shouldMapOtherErrorStatusesToBadGatewayWithoutLeakingUpstreamBody() {
        status.set(400);
        responseBody.set("{\"message\":\"detalhe interno sensível\"}");
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "internal-token");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.PaymentIntegrationException integration =
                            (CustomExceptions.PaymentIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(502);
                    assertThat(integration.getMessage()).doesNotContain("sensível");
                });
    }

    @Test
    void shouldMapMalformedOrIncompleteResponseToBadGateway() {
        status.set(200);
        responseBody.set("{\"id\":\"only-id\"}");
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "internal-token");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(502);
    }

    @Test
    void shouldMapCommunicationFailureToServiceUnavailable() {
        String url = baseUrl();
        server.stop(0);
        server = null;
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, url, "internal-token");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(503);
    }

    @Test
    void shouldFailClosedWhenInternalTokenIsBlank() {
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "  ");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.PaymentIntegrationException) ex).getStatus())
                .isEqualTo(503);
        assertThat(calls.get()).isZero();
    }

    @Test
    void shouldFallbackBaseAndFeeWhenUpstreamOmitsNewFields() {
        responseBody.set("""
                {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "stripePaymentLinkId": "plink_123",
                  "url": "https://checkout.stripe.com/c/pay/plink_123",
                  "amountCents": 2600,
                  "status": "ACTIVE"
                }
                """);
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "internal-token");

        PaymentLinkResult result = client.createPaymentLink(command());

        assertThat(result.amountCents()).isEqualTo(2600L);
        assertThat(result.baseAmountCents()).isEqualTo(2550L);
        assertThat(result.feeAmountCents()).isEqualTo(50L);
    }

    @Test
    void shouldPropagateConnectConflictMessage() {
        status.set(409);
        responseBody.set("{\"message\":\"Conclua o cadastro da conta de recebimento no Stripe\"}");
        HttpPaymentsClient client = new HttpPaymentsClient(objectMapper, baseUrl(), "internal-token");

        assertThatThrownBy(() -> client.createPaymentLink(command()))
                .isInstanceOf(CustomExceptions.PaymentIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.PaymentIntegrationException integration =
                            (CustomExceptions.PaymentIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(409);
                    assertThat(integration.getMessage())
                            .isEqualTo("Conclua o cadastro da conta de recebimento no Stripe");
                });
    }

}
