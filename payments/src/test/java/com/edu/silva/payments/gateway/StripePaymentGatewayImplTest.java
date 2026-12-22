package com.edu.silva.payments.gateway;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatePaymentLinkCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPaymentLink;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StripePaymentGatewayImplTest {

    private static final String WEBHOOK_SECRET = "whsec_test_secret";

    private ObjectMapper objectMapper;
    private String eventPayload;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        eventPayload = """
                {
                  "id": "evt_123",
                  "object": "event",
                  "api_version": "2025-09-30.basil",
                  "created": 1700000000,
                  "data": {
                    "object": {
                      "id": "cs_123",
                      "object": "checkout.session",
                      "payment_link": "plink_123",
                      "payment_status": "paid",
                      "amount_total": 12345,
                      "currency": "brl",
                      "status": "complete"
                    }
                  },
                  "livemode": false,
                  "type": "checkout.session.completed"
                }
                """;
    }

    private StripePaymentGatewayImpl gateway(String secretKey, String webhookSecret, String apiBase) {
        return new StripePaymentGatewayImpl(objectMapper, secretKey, webhookSecret, apiBase);
    }

    private String signature(String payload, String secret, long timestamp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String validSignature(String payload) {
        return signature(payload, WEBHOOK_SECRET, Instant.now().getEpochSecond());
    }

    @Test
    void shouldReturnNotConfiguredWhenSecretKeyIsMissing() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        assertThatThrownBy(() -> gateway.createPaymentLink(new CreatePaymentLinkCommand(
                1000L, "BRL", "Orçamento", "Descrição", null)))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
    }

    @Test
    void shouldReturnNotConfiguredWhenWebhookSecretIsMissing() {
        StripePaymentGatewayImpl gateway = gateway("sk_test", "", "");

        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(eventPayload, "sig"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
    }

    @Test
    void shouldReturnNotConfiguredWhenDeactivatingWithoutSecretKey() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        assertThatThrownBy(() -> gateway.deactivatePaymentLink("plink_old"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
    }

    @Test
    void shouldVerifyAndParseValidWebhookSignature() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent event = gateway.verifyAndParseWebhook(
                eventPayload, validSignature(eventPayload));

        assertThat(event.eventId()).isEqualTo("evt_123");
        assertThat(event.eventType()).isEqualTo("checkout.session.completed");
        assertThat(event.stripePaymentLinkId()).isEqualTo("plink_123");
        assertThat(event.paymentStatus()).isEqualTo("paid");
        assertThat(event.amountTotal()).isEqualTo(12345L);
        assertThat(event.currency()).isEqualTo("brl");
        assertThat(event.checkoutStatus()).isEqualTo("complete");
    }

    @Test
    void shouldExtractPaymentLinkIdWhenObjectIsExpanded() {
        String payload = eventPayload.replace("\"payment_link\": \"plink_123\"",
                "\"payment_link\": {\"id\": \"plink_expanded\"}");
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent event = gateway.verifyAndParseWebhook(payload, validSignature(payload));

        assertThat(event.stripePaymentLinkId()).isEqualTo("plink_expanded");
    }

    @Test
    void shouldReturnNullFieldsWhenWebhookObjectOmitsThem() {
        String payload = """
                {"id":"evt_2","object":"event","data":{"object":{}},"type":"payment_intent.created"}
                """;
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent event = gateway.verifyAndParseWebhook(payload, validSignature(payload));

        assertThat(event.stripePaymentLinkId()).isNull();
        assertThat(event.paymentStatus()).isNull();
        assertThat(event.amountTotal()).isNull();
        assertThat(event.currency()).isNull();
    }

    @Test
    void shouldRejectInvalidSignature() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");
        String invalidSignature = signature(eventPayload, "another-secret", Instant.now().getEpochSecond());

        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(eventPayload, invalidSignature))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);
    }

    @Test
    void shouldRejectMissingOrBlankSignature() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(eventPayload, null))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(eventPayload, " "))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);
    }

    @Test
    void shouldRejectMalformedPayloadWithValidSignature() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");
        String malformed = "not-json";

        assertThatThrownBy(() -> gateway.verifyAndParseWebhook(malformed, validSignature(malformed)))
                .isInstanceOfAny(
                        PaymentExceptions.InvalidWebhookPayloadException.class,
                        PaymentExceptions.InvalidWebhookSignatureException.class);
    }

    @Test
    void shouldIgnoreBlankIdOnDeactivate() {
        StripePaymentGatewayImpl gateway = gateway("sk_test", WEBHOOK_SECRET, "http://localhost:1");

        gateway.deactivatePaymentLink("  ");
    }

    private HttpServer server;
    private final List<RecordedRequest> requests = new ArrayList<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);

    private record RecordedRequest(String method, String path, String body) {
    }

    @BeforeEach
    void startServer() throws IOException {
        requests.clear();
        responseStatus.set(200);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handleStripeRequest);
        server.start();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void handleStripeRequest(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new RecordedRequest(
                exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
                URLDecoder.decode(body, StandardCharsets.UTF_8)));
        String responseJson = """
                {"id":"plink_local","object":"payment_link","url":"https://checkout.stripe.com/c/pay/plink_local","active":true,"currency":"brl"}
                """;
        byte[] responseBytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(responseStatus.get(), responseBytes.length);
        exchange.getResponseBody().write(responseBytes);
        exchange.close();
    }

    private String apiBase() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void shouldCreateStripePaymentLinkViaSdkWithInlinePriceData() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        CreatedPaymentLink created = gateway.createPaymentLink(new CreatePaymentLinkCommand(
                12345L, "BRL", "Proposta X", "Pagamento de orçamento",
                "https://app.example.com/return"));

        assertThat(created.stripePaymentLinkId()).isEqualTo("plink_local");
        assertThat(created.url()).isEqualTo("https://checkout.stripe.com/c/pay/plink_local");
        assertThat(requests).hasSize(1);
        RecordedRequest request = requests.get(0);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/payment_links");
        assertThat(request.body())
                .contains("currency=brl")
                .contains("line_items[0][price_data][unit_amount]=12345")
                .contains("line_items[0][quantity]=1")
                .contains("line_items[0][price_data][product_data][name]=Proposta X")
                .contains("line_items[0][price_data][product_data][description]=Pagamento de orçamento")
                .contains("after_completion[type]=redirect")
                .contains("after_completion[redirect][url]=https://app.example.com/return");
    }

    @Test
    void shouldOmitAfterCompletionWhenReturnUrlIsAbsent() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        gateway.createPaymentLink(new CreatePaymentLinkCommand(
                500L, "BRL", "Orçamento", "Pagamento de orçamento", null));

        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).body())
                .contains("line_items[0][price_data][unit_amount]=500")
                .doesNotContain("after_completion");
    }

    @Test
    void shouldDeactivateStripePaymentLinkViaSdk() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        gateway.deactivatePaymentLink("plink_old");

        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).method()).isEqualTo("POST");
        assertThat(requests.get(0).path()).isEqualTo("/v1/payment_links/plink_old");
        assertThat(requests.get(0).body()).contains("active=false");
    }

    @Test
    void shouldMapStripeErrorResponseToGatewayExceptionWithoutLeakingDetails() {
        responseStatus.set(402);
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        assertThatThrownBy(() -> gateway.createPaymentLink(new CreatePaymentLinkCommand(
                500L, "BRL", "Orçamento", "Pagamento de orçamento", null)))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Falha ao criar link de pagamento no provedor");
    }
}
