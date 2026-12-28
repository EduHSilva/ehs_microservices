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
import java.util.concurrent.atomic.AtomicReference;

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
        return new StripePaymentGatewayImpl(objectMapper, secretKey, webhookSecret, "", apiBase);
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

        assertThatThrownBy(() -> gateway.deactivatePaymentLink("plink_old", null))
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

        gateway.deactivatePaymentLink("  ", null);
    }

    private HttpServer server;
    private final List<RecordedRequest> requests = new ArrayList<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> customResponse = new AtomicReference<>();

    private record RecordedRequest(String method, String path, String query, String body) {
    }

    @BeforeEach
    void startServer() throws IOException {
        requests.clear();
        responseStatus.set(200);
        customResponse.set(null);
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
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        requests.add(new RecordedRequest(method, path, exchange.getRequestURI().getQuery(), URLDecoder.decode(body, StandardCharsets.UTF_8)));
        String responseJson = responseFor(path);
        byte[] responseBytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(responseStatus.get(), responseBytes.length);
        exchange.getResponseBody().write(responseBytes);
        exchange.close();
    }

    private String responseFor(String path) {
        if (customResponse.get() != null) {
            return customResponse.get();
        }
        if (path.startsWith("/v1/customers")) {
            return "{\"id\":\"cus_local\",\"object\":\"customer\"}";
        }
        if (path.startsWith("/v1/checkout/sessions")) {
            return """
                    {"id":"cs_local","object":"checkout.session","url":"https://checkout.stripe.com/cs_local","expires_at":1800000000,"status":"open"}
                    """;
        }
        if (path.startsWith("/v1/billing_portal/sessions")) {
            return """
                    {"id":"bps_local","object":"billing_portal.session","url":"https://billing.stripe.com/p/session"}
                    """;
        }
        if (path.startsWith("/v1/subscriptions/")) {
            return """
                    {"id":"sub_local","object":"subscription","customer":"cus_local","status":"active",
                     "cancel_at_period_end":false,"trial_end":1700003600,
                     "metadata":{"userId":"user-1","planCode":"FINANCES","cycle":"MONTHLY"},
                     "items":{"object":"list","data":[
                       {"id":"si_local","object":"subscription_item",
                        "price":{"id":"price_local","object":"price"},
                        "current_period_start":1700000000,"current_period_end":1702592000}
                     ]}}
                    """;
        }
        if (path.startsWith("/v1/invoice_payments")) {
            return """
                    {"object":"list","data":[
                      {"id":"inpay_local","object":"invoice_payment",
                       "payment":{"type":"payment_intent","charge":"ch_local","payment_intent":"pi_local","status":"paid"}}
                    ],"has_more":false,"url":"/v1/invoice_payments"}
                    """;
        }
        if (path.startsWith("/v1/invoices")) {
            return """
                    {"object":"list","data":[
                      {"id":"in_local","object":"invoice","status":"paid","amount_paid":2000,"currency":"brl"}
                    ],"has_more":false,"url":"/v1/invoices"}
                    """;
        }
        if (path.startsWith("/v1/refunds")) {
            return """
                    {"id":"re_local","object":"refund","amount":2000,"currency":"brl","status":"succeeded","charge":"ch_local"}
                    """;
        }
        return """
                {"id":"plink_local","object":"payment_link","url":"https://checkout.stripe.com/c/pay/plink_local","active":true,"currency":"brl"}
                """;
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

        gateway.deactivatePaymentLink("plink_old", null);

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

    @Test
    void shouldParseSubscriptionWebhookEventFields() {
        String payload = """
                {
                  "id": "evt_sub",
                  "object": "event",
                  "data": {
                    "object": {
                      "id": "sub_123",
                      "object": "subscription",
                      "customer": "cus_123",
                      "metadata": {"userId": "user-1", "planCode": "ALL", "cycle": "YEARLY"}
                    }
                  },
                  "type": "customer.subscription.updated"
                }
                """;
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent event = gateway.verifyAndParseWebhook(payload, validSignature(payload));

        assertThat(event.eventType()).isEqualTo("customer.subscription.updated");
        assertThat(event.subscriptionId()).isEqualTo("sub_123");
        assertThat(event.customerId()).isEqualTo("cus_123");
        assertThat(event.checkoutSessionId()).isNull();
        assertThat(event.metadataUserId()).isEqualTo("user-1");
        assertThat(event.metadataPlanCode()).isEqualTo("ALL");
        assertThat(event.metadataCycle()).isEqualTo("YEARLY");
    }

    @Test
    void shouldParseInvoiceWebhookSubscriptionAndCheckoutSubscriptionFields() {
        String invoicePayload = """
                {
                  "id": "evt_inv",
                  "object": "event",
                  "data": {
                    "object": {
                      "id": "in_123",
                      "object": "invoice",
                      "customer": "cus_123",
                      "parent": {
                        "subscription_details": {
                          "subscription": "sub_from_parent",
                          "metadata": {"userId": "user-2", "planCode": "BUDGETS", "cycle": "MONTHLY"}
                        }
                      }
                    }
                  },
                  "type": "invoice.payment_failed"
                }
                """;
        String checkoutPayload = """
                {
                  "id": "evt_cs_sub",
                  "object": "event",
                  "data": {
                    "object": {
                      "id": "cs_123",
                      "object": "checkout.session",
                      "mode": "subscription",
                      "subscription": "sub_from_checkout",
                      "customer": "cus_123",
                      "client_reference_id": "user-3",
                      "payment_status": "no_payment_required"
                    }
                  },
                  "type": "checkout.session.completed"
                }
                """;
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent invoiceEvent = gateway.verifyAndParseWebhook(
                invoicePayload, validSignature(invoicePayload));
        assertThat(invoiceEvent.subscriptionId()).isEqualTo("sub_from_parent");
        assertThat(invoiceEvent.customerId()).isEqualTo("cus_123");
        assertThat(invoiceEvent.metadataUserId()).isEqualTo("user-2");
        assertThat(invoiceEvent.metadataPlanCode()).isEqualTo("BUDGETS");
        assertThat(invoiceEvent.metadataCycle()).isEqualTo("MONTHLY");

        StripeWebhookEvent checkoutEvent = gateway.verifyAndParseWebhook(
                checkoutPayload, validSignature(checkoutPayload));
        assertThat(checkoutEvent.subscriptionId()).isEqualTo("sub_from_checkout");
        assertThat(checkoutEvent.checkoutSessionId()).isEqualTo("cs_123");
        assertThat(checkoutEvent.customerId()).isEqualTo("cus_123");
        assertThat(checkoutEvent.metadataUserId()).isEqualTo("user-3");
        assertThat(checkoutEvent.paymentStatus()).isEqualTo("no_payment_required");
    }

    @Test
    void shouldParseExpiredSubscriptionCheckoutWithoutPaymentLink() {
        String payload = """
                {"id":"evt_exp","object":"event","data":{"object":{"id":"cs_exp","object":"checkout.session"}},
                 "type":"checkout.session.expired"}
                """;
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        StripeWebhookEvent event = gateway.verifyAndParseWebhook(payload, validSignature(payload));

        assertThat(event.stripePaymentLinkId()).isNull();
        assertThat(event.checkoutSessionId()).isEqualTo("cs_exp");
        assertThat(event.subscriptionId()).isNull();
    }

    @Test
    void shouldCreateCustomerCheckoutAndPortalViaSdk() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        var customer = gateway.createCustomer(new StripePaymentGateway.CreateCustomerCommand(
                "user-1", "maria@example.com", "Maria", java.util.Map.of("userId", "user-1")));
        assertThat(customer.stripeCustomerId()).isEqualTo("cus_local");
        assertThat(requests.get(0).method()).isEqualTo("POST");
        assertThat(requests.get(0).path()).isEqualTo("/v1/customers");
        assertThat(requests.get(0).body())
                .contains("email=maria@example.com")
                .contains("name=Maria")
                .contains("metadata[userId]=user-1");

        var session = gateway.createCheckoutSession(new StripePaymentGateway.CreateCheckoutSessionCommand(
                "cus_local", "price_fin", "https://app/success", "https://app/cancel", 3,
                java.util.Map.of("userId", "user-1", "planCode", "FINANCES", "cycle", "MONTHLY"),
                "user-1"));
        assertThat(session.sessionId()).isEqualTo("cs_local");
        assertThat(session.url()).isEqualTo("https://checkout.stripe.com/cs_local");
        assertThat(session.expiresAt()).isEqualTo(Instant.ofEpochSecond(1800000000L));
        RecordedRequest checkoutRequest = requests.get(1);
        assertThat(checkoutRequest.path()).isEqualTo("/v1/checkout/sessions");
        assertThat(checkoutRequest.body())
                .contains("mode=subscription")
                .contains("customer=cus_local")
                .contains("success_url=https://app/success")
                .contains("cancel_url=https://app/cancel")
                .contains("line_items[0][price]=price_fin")
                .contains("line_items[0][quantity]=1")
                .contains("subscription_data[trial_period_days]=3")
                .contains("metadata[planCode]=FINANCES")
                .contains("subscription_data[metadata][cycle]=MONTHLY")
                .contains("client_reference_id=user-1");

        var portal = gateway.createPortalSession("cus_local", "https://app/portal");
        assertThat(portal.url()).isEqualTo("https://billing.stripe.com/p/session");
        RecordedRequest portalRequest = requests.get(2);
        assertThat(portalRequest.path()).isEqualTo("/v1/billing_portal/sessions");
        assertThat(portalRequest.body())
                .contains("customer=cus_local")
                .contains("return_url=https://app/portal");
    }

    @Test
    void shouldRetrieveUpdateCancelAndExpireSubscriptionViaSdk() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        var state = gateway.retrieveSubscription("sub_local");
        assertThat(state.subscriptionId()).isEqualTo("sub_local");
        assertThat(state.customerId()).isEqualTo("cus_local");
        assertThat(state.status()).isEqualTo("active");
        assertThat(state.priceId()).isEqualTo("price_local");
        assertThat(state.currentPeriodStart()).isEqualTo(Instant.ofEpochSecond(1700000000L));
        assertThat(state.currentPeriodEnd()).isEqualTo(Instant.ofEpochSecond(1702592000L));
        assertThat(state.cancelAtPeriodEnd()).isFalse();
        assertThat(state.trialEnd()).isEqualTo(Instant.ofEpochSecond(1700003600L));
        assertThat(state.metadata()).containsEntry("planCode", "FINANCES");
        assertThat(requests.get(0).method()).isEqualTo("GET");
        assertThat(requests.get(0).path()).isEqualTo("/v1/subscriptions/sub_local");

        gateway.updateCancelAtPeriodEnd("sub_local", true);
        assertThat(requests.get(1).method()).isEqualTo("POST");
        assertThat(requests.get(1).path()).isEqualTo("/v1/subscriptions/sub_local");
        assertThat(requests.get(1).body()).contains("cancel_at_period_end=true");

        gateway.cancelSubscription("sub_local");
        assertThat(requests.get(2).method()).isEqualTo("DELETE");
        assertThat(requests.get(2).path()).isEqualTo("/v1/subscriptions/sub_local");

        gateway.expireCheckoutSession("cs_local");
        assertThat(requests.get(3).method()).isEqualTo("POST");
        assertThat(requests.get(3).path()).isEqualTo("/v1/checkout/sessions/cs_local/expire");
    }

    @Test
    void shouldTreatCancelAtAsScheduledCancellationDuringTrial() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());
        customResponse.set("""
                {"id":"sub_local","object":"subscription","customer":"cus_local","status":"trialing",
                 "cancel_at":1798688194,"canceled_at":1798429173,"cancel_at_period_end":false,
                 "trial_end":1798688194,
                 "items":{"object":"list","data":[
                   {"id":"si_local","object":"subscription_item",
                    "price":{"id":"price_local","object":"price"},
                    "current_period_start":1798429173,"current_period_end":1798688194}
                 ]}}
                """);

        var state = gateway.retrieveSubscription("sub_local");

        assertThat(state.status()).isEqualTo("trialing");
        assertThat(state.cancelAtPeriodEnd()).isTrue();
    }

    @Test
    void shouldNotTreatCanceledSubscriptionAsScheduledCancellation() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());
        customResponse.set("""
                {"id":"sub_local","object":"subscription","customer":"cus_local","status":"canceled",
                 "cancel_at":1798688194,"canceled_at":1798429173,"cancel_at_period_end":false,
                 "items":{"object":"list","data":[
                   {"id":"si_local","object":"subscription_item",
                    "price":{"id":"price_local","object":"price"},
                    "current_period_start":1798429173,"current_period_end":1798688194}
                 ]}}
                """);

        var state = gateway.retrieveSubscription("sub_local");

        assertThat(state.status()).isEqualTo("canceled");
        assertThat(state.cancelAtPeriodEnd()).isFalse();
    }

    @Test
    void shouldRefundLatestPaidInvoiceChargeViaSdk() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", WEBHOOK_SECRET, apiBase());

        var refund = gateway.refundLatestCharge("sub_local");

        assertThat(refund).isPresent();
        assertThat(refund.get().refundId()).isEqualTo("re_local");
        assertThat(refund.get().chargeId()).isEqualTo("ch_local");
        assertThat(refund.get().paymentIntentId()).isEqualTo("pi_local");
        assertThat(refund.get().amountCents()).isEqualTo(2000L);
        assertThat(refund.get().currency()).isEqualTo("BRL");
        assertThat(refund.get().status()).isEqualTo("succeeded");

        assertThat(requests).hasSize(3);
        assertThat(requests.get(0).path()).isEqualTo("/v1/invoices");
        assertThat(URLDecoder.decode(requests.get(0).query(), StandardCharsets.UTF_8))
                .contains("subscription=sub_local")
                .contains("status=paid")
                .contains("limit=1");
        assertThat(requests.get(1).path()).isEqualTo("/v1/invoice_payments");
        assertThat(URLDecoder.decode(requests.get(1).query(), StandardCharsets.UTF_8))
                .contains("invoice=in_local")
                .contains("status=paid");
        assertThat(requests.get(2).method()).isEqualTo("POST");
        assertThat(requests.get(2).path()).isEqualTo("/v1/refunds");
        assertThat(requests.get(2).body()).contains("charge=ch_local");
    }

    @Test
    void shouldReturnNotConfiguredForNewMethodsWithoutSecretKey() {
        StripePaymentGatewayImpl gateway = gateway("", WEBHOOK_SECRET, "");

        assertThatThrownBy(() -> gateway.createCustomer(
                new StripePaymentGateway.CreateCustomerCommand("u", null, null, java.util.Map.of())))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.createCheckoutSession(
                new StripePaymentGateway.CreateCheckoutSessionCommand(
                        "cus", "price", "s", "c", null, java.util.Map.of(), null)))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.createPortalSession("cus", "https://app"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.retrieveSubscription("sub"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.cancelSubscription("sub"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.updateCancelAtPeriodEnd("sub", true))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.refundLatestCharge("sub"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.expireCheckoutSession("cs"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
    }
}
