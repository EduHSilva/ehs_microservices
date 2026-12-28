package com.edu.silva.payments.gateway;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateExpressAccountCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatePaymentLinkCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPaymentLink;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeAccountState;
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

class StripeConnectGatewayTest {

    private static final String WEBHOOK_SECRET = "whsec_main";
    private static final String CONNECT_WEBHOOK_SECRET = "whsec_connect";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<RecordedRequest> requests = new ArrayList<>();
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> customResponse = new AtomicReference<>();
    private HttpServer server;

    private record RecordedRequest(
            String method,
            String path,
            String query,
            String body,
            String stripeAccountHeader
    ) {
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
        String body = URLDecoder.decode(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        String stripeAccount = exchange.getRequestHeaders().getFirst("Stripe-Account");
        requests.add(new RecordedRequest(
                method, path, exchange.getRequestURI().getQuery(), body, stripeAccount));
        String responseJson = responseFor(method, path);
        byte[] responseBytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(responseStatus.get(), responseBytes.length);
        exchange.getResponseBody().write(responseBytes);
        exchange.close();
    }

    private String responseFor(String method, String path) {
        if (customResponse.get() != null) {
            return customResponse.get();
        }
        if (path.equals("/v1/accounts") && method.equals("POST")) {
            return """
                    {"id":"acct_local","object":"account","type":"express","country":"BR",
                     "email":"owner@example.com","charges_enabled":false,"payouts_enabled":false,
                     "details_submitted":false,
                     "requirements":{"currently_due":["external_account"],
                       "past_due":["business_profile.url"],"disabled_reason":"requirements.past_due"}}
                    """;
        }
        if (path.equals("/v1/accounts/acct_local") && method.equals("GET")) {
            return """
                    {"id":"acct_local","object":"account","type":"express","country":"BR",
                     "email":"refreshed@example.com","charges_enabled":true,"payouts_enabled":true,
                     "details_submitted":true,"requirements":{"currently_due":[],"past_due":[]}}
                    """;
        }
        if (path.equals("/v1/accounts/acct_local/login_links")) {
            return """
                    {"object":"login_link","created":1700000000,
                     "url":"https://connect.stripe.com/express/abc"}
                    """;
        }
        if (path.equals("/v1/account_links")) {
            return """
                    {"object":"account_link","created":1700000000,"expires_at":1700000300,
                     "url":"https://connect.stripe.com/setup/abc"}
                    """;
        }
        return """
                {"id":"plink_local","object":"payment_link","url":"https://checkout.stripe.com/c/pay/plink_local","active":true,"currency":"brl"}
                """;
    }

    private String apiBase() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private StripePaymentGatewayImpl gateway(String secretKey, String connectSecret) {
        return new StripePaymentGatewayImpl(
                objectMapper, secretKey, WEBHOOK_SECRET, connectSecret, apiBase());
    }

    private String signature(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            long timestamp = Instant.now().getEpochSecond();
            byte[] hash = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void shouldCreateDestinationChargePaymentLinkWithFeeLineAndTransferData() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        CreatedPaymentLink created = gateway.createPaymentLink(new CreatePaymentLinkCommand(
                12899L, 12345L, 554L, "brl", "Orçamento",
                "Pagamento de orçamento", "https://app.example.com/return",
                "acct_local", "budget-1", "user-1"));

        assertThat(created.stripePaymentLinkId()).isEqualTo("plink_local");
        assertThat(requests).hasSize(1);
        RecordedRequest request = requests.get(0);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/payment_links");
        assertThat(request.stripeAccountHeader()).isNull();
        assertThat(request.body())
                .contains("line_items[0][price_data][unit_amount]=12345")
                .contains("line_items[0][price_data][product_data][name]=Orçamento")
                .contains("line_items[1][price_data][unit_amount]=554")
                .contains("line_items[1][price_data][product_data][name]=Taxa de pagamento (cartão)")
                .contains("payment_method_types[0]=card")
                .contains("payment_method_types[1]=pix")
                .contains("transfer_data[destination]=acct_local")
                .contains("transfer_data[amount]=12345")
                .contains("metadata[budgetId]=budget-1")
                .contains("metadata[userId]=user-1");
    }

    @Test
    void shouldOmitFeeLineAndTransferDataWhenFeeIsZeroAndAccountAbsent() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        gateway.createPaymentLink(new CreatePaymentLinkCommand(
                12345L, 12345L, 0L, "BRL", "Orçamento",
                "Pagamento de orçamento", null, null, null, null));

        RecordedRequest request = requests.get(0);
        assertThat(request.stripeAccountHeader()).isNull();
        assertThat(request.body())
                .contains("line_items[0][price_data][unit_amount]=12345")
                .doesNotContain("line_items[1]")
                .doesNotContain("transfer_data")
                .doesNotContain("metadata[budgetId]")
                .doesNotContain("metadata[userId]");
    }

    @Test
    void shouldDeactivatePlatformOwnedLinkWithoutConnectedAccountHeader() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        gateway.deactivatePaymentLink("plink_old");

        RecordedRequest request = requests.get(0);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/payment_links/plink_old");
        assertThat(request.stripeAccountHeader()).isNull();
        assertThat(request.body()).contains("active=false");
    }

    @Test
    void shouldCreateExpressAccountWithCapabilitiesAndParseState() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        StripeAccountState state = gateway.createExpressAccount(new CreateExpressAccountCommand(
                "user-1", "owner@example.com", null, "BR"));

        assertThat(state.stripeAccountId()).isEqualTo("acct_local");
        assertThat(state.chargesEnabled()).isFalse();
        assertThat(state.payoutsEnabled()).isFalse();
        assertThat(state.detailsSubmitted()).isFalse();
        assertThat(state.requirementsDue())
                .containsExactly("external_account", "business_profile.url");
        assertThat(state.disabledReason()).isEqualTo("requirements.past_due");
        assertThat(state.country()).isEqualTo("BR");
        assertThat(state.email()).isEqualTo("owner@example.com");
        RecordedRequest request = requests.get(0);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/accounts");
        assertThat(request.body())
                .contains("type=express")
                .contains("country=BR")
                .contains("default_currency=brl")
                .contains("email=owner@example.com")
                .contains("capabilities[card_payments][requested]=true")
                .contains("capabilities[pix_payments][requested]=true")
                .contains("capabilities[transfers][requested]=true")
                .contains("metadata[userId]=user-1");
    }

    @Test
    void shouldCreateExpressAccountWithoutEmailWhenAbsent() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        gateway.createExpressAccount(new CreateExpressAccountCommand("user-1", null, null, "BR"));

        assertThat(requests.get(0).body()).doesNotContain("email=");
    }

    @Test
    void shouldRetrieveAccountAndParseReadyState() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        StripeAccountState state = gateway.retrieveAccount("acct_local");

        assertThat(state.stripeAccountId()).isEqualTo("acct_local");
        assertThat(state.chargesEnabled()).isTrue();
        assertThat(state.payoutsEnabled()).isTrue();
        assertThat(state.detailsSubmitted()).isTrue();
        assertThat(state.requirementsDue()).isEmpty();
        assertThat(state.email()).isEqualTo("refreshed@example.com");
        assertThat(requests.get(0).method()).isEqualTo("GET");
        assertThat(requests.get(0).path()).isEqualTo("/v1/accounts/acct_local");
    }

    @Test
    void shouldRejectBlankAccountIdOnRetrieveAndLoginLink() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        assertThatThrownBy(() -> gateway.retrieveAccount(" "))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> gateway.createAccountLoginLink(null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThat(requests).isEmpty();
    }

    @Test
    void shouldCreateAccountOnboardingAndLoginLinks() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        String onboarding = gateway.createAccountOnboardingLink(
                "acct_local", "https://app/refresh", "https://app/return");
        String login = gateway.createAccountLoginLink("acct_local");

        assertThat(onboarding).isEqualTo("https://connect.stripe.com/setup/abc");
        assertThat(login).isEqualTo("https://connect.stripe.com/express/abc");
        RecordedRequest onboardingRequest = requests.get(0);
        assertThat(onboardingRequest.method()).isEqualTo("POST");
        assertThat(onboardingRequest.path()).isEqualTo("/v1/account_links");
        assertThat(onboardingRequest.body())
                .contains("account=acct_local")
                .contains("type=account_onboarding")
                .contains("refresh_url=https://app/refresh")
                .contains("return_url=https://app/return");
        RecordedRequest loginRequest = requests.get(1);
        assertThat(loginRequest.method()).isEqualTo("POST");
        assertThat(loginRequest.path()).isEqualTo("/v1/accounts/acct_local/login_links");
    }

    @Test
    void shouldSanitizeStripeErrorsForConnectOperations() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);
        responseStatus.set(402);

        assertThatThrownBy(() -> gateway.createExpressAccount(
                new CreateExpressAccountCommand("u", null, null, "BR")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Falha ao criar conta de recebimento no provedor de pagamento");
        assertThatThrownBy(() -> gateway.retrieveAccount("acct_local"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Falha ao consultar conta de recebimento no provedor de pagamento");
        assertThatThrownBy(() -> gateway.createAccountOnboardingLink("acct_local", "r", "ret"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Falha ao iniciar cadastro de recebimento no provedor de pagamento");
        assertThatThrownBy(() -> gateway.createAccountLoginLink("acct_local"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Falha ao abrir o painel de recebimentos no provedor de pagamento");
    }

    @Test
    void shouldRejectInvalidProviderResponsesForConnectOperations() {
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);
        customResponse.set("{\"object\":\"account\"}");

        assertThatThrownBy(() -> gateway.createExpressAccount(
                new CreateExpressAccountCommand("u", null, null, "BR")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Resposta inválida do provedor de pagamento");
        assertThatThrownBy(() -> gateway.createAccountOnboardingLink("acct_local", "r", "ret"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Resposta inválida do provedor de pagamento");
        assertThatThrownBy(() -> gateway.createAccountLoginLink("acct_local"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class)
                .hasMessage("Resposta inválida do provedor de pagamento");
    }

    @Test
    void shouldReturnNotConfiguredForConnectOperationsWithoutSecretKey() {
        StripePaymentGatewayImpl gateway = gateway("", CONNECT_WEBHOOK_SECRET);

        assertThatThrownBy(() -> gateway.createExpressAccount(
                new CreateExpressAccountCommand("u", null, null, "BR")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.retrieveAccount("acct_local"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.createAccountOnboardingLink("acct_local", "r", "ret"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        assertThatThrownBy(() -> gateway.createAccountLoginLink("acct_local"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
    }

    @Test
    void shouldVerifyAndParseAccountUpdatedConnectWebhook() {
        String payload = """
                {
                  "id": "evt_acct_updated",
                  "object": "event",
                  "account": "acct_1",
                  "type": "account.updated",
                  "data": {
                    "object": {
                      "id": "acct_1",
                      "object": "account",
                      "charges_enabled": true,
                      "payouts_enabled": true,
                      "details_submitted": true,
                      "country": "BR",
                      "email": "owner@example.com",
                      "requirements": {
                        "currently_due": ["external_account"],
                        "past_due": ["business_profile.url", "external_account"]
                      }
                    }
                  }
                }
                """;
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        StripeWebhookEvent event = gateway.verifyAndParseConnectWebhook(
                payload, signature(payload, CONNECT_WEBHOOK_SECRET));

        assertThat(event.eventId()).isEqualTo("evt_acct_updated");
        assertThat(event.eventType()).isEqualTo("account.updated");
        assertThat(event.connectedAccountId()).isEqualTo("acct_1");
        assertThat(event.accountChargesEnabled()).isTrue();
        assertThat(event.accountPayoutsEnabled()).isTrue();
        assertThat(event.accountDetailsSubmitted()).isTrue();
        assertThat(event.accountRequirementsDue())
                .containsExactly("external_account", "business_profile.url");
        assertThat(event.accountDisabledReason()).isNull();
        assertThat(event.accountCountry()).isEqualTo("BR");
        assertThat(event.accountEmail()).isEqualTo("owner@example.com");
        assertThat(event.accountDeleted()).isFalse();
    }

    @Test
    void shouldParseDeauthorizedConnectWebhookAsDeleted() {
        String payload = """
                {
                  "id": "evt_deauth",
                  "object": "event",
                  "account": "acct_1",
                  "type": "account.application.deauthorized",
                  "data": {"object": {"id": "acct_1", "object": "account"}}
                }
                """;
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        StripeWebhookEvent event = gateway.verifyAndParseConnectWebhook(
                payload, signature(payload, CONNECT_WEBHOOK_SECRET));

        assertThat(event.eventType()).isEqualTo("account.application.deauthorized");
        assertThat(event.connectedAccountId()).isEqualTo("acct_1");
        assertThat(event.accountDeleted()).isTrue();
    }

    @Test
    void shouldParsePaymentEventDeliveredThroughConnectWebhook() {
        String payload = """
                {
                  "id": "evt_connect_pay",
                  "object": "event",
                  "account": "acct_1",
                  "type": "checkout.session.completed",
                  "data": {
                    "object": {
                      "id": "cs_1",
                      "object": "checkout.session",
                      "payment_link": "plink_1",
                      "payment_status": "paid",
                      "amount_total": 12899,
                      "currency": "brl",
                      "status": "complete"
                    }
                  }
                }
                """;
        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);

        StripeWebhookEvent event = gateway.verifyAndParseConnectWebhook(
                payload, signature(payload, CONNECT_WEBHOOK_SECRET));

        assertThat(event.stripePaymentLinkId()).isEqualTo("plink_1");
        assertThat(event.paymentStatus()).isEqualTo("paid");
        assertThat(event.amountTotal()).isEqualTo(12899L);
        assertThat(event.connectedAccountId()).isEqualTo("acct_1");
    }

    @Test
    void shouldRejectConnectWebhookWhenSecretIsMissingOrSignatureDoesNotMatch() {
        String payload = "{\"id\":\"evt_1\",\"type\":\"account.updated\",\"data\":{\"object\":{}}}";
        StripePaymentGatewayImpl unconfigured = gateway("sk_test_local", "");

        assertThatThrownBy(() -> unconfigured.verifyAndParseConnectWebhook(payload, "sig"))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class)
                .hasMessage("Webhook indisponível: Stripe Connect não configurado");

        StripePaymentGatewayImpl gateway = gateway("sk_test_local", CONNECT_WEBHOOK_SECRET);
        assertThatThrownBy(() -> gateway.verifyAndParseConnectWebhook(
                payload, signature(payload, WEBHOOK_SECRET)))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyAndParseConnectWebhook(payload, null))
                .isInstanceOf(PaymentExceptions.InvalidWebhookSignatureException.class);
    }
}
