package com.edu.silva.budgets.client;

import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpFinancesClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("{}");
    private final AtomicReference<String> requestMethod = new AtomicReference<>();
    private final AtomicReference<String> requestPath = new AtomicReference<>();
    private final AtomicReference<String> requestToken = new AtomicReference<>();
    private final AtomicReference<String> requestUserId = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void setUp() throws IOException {
        status.set(200);
        calls.set(0);
        requestBody.set(null);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            requestMethod.set(exchange.getRequestMethod());
            requestPath.set(exchange.getRequestURI().getPath());
            requestToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            requestUserId.set(exchange.getRequestHeaders().getFirst("X-User-ID"));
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

    private HttpFinancesClient client(String token) {
        return new HttpFinancesClient(objectMapper, baseUrl() + "/", token);
    }

    @Test
    void shouldListOwnedAccountsWithInternalHeadersAndParseData() {
        UUID userId = UUID.randomUUID();
        responseBody.set("""
                {"message":"ok","data":[
                  {"id":"acc-1","name":"PJ Principal","type":"PJ","currency":"BRL"},
                  {"id":"acc-2","name":"Pessoal","type":"PF","currency":"BRL"}
                ]}
                """);

        List<FinanceAccountResult> accounts = client("secret").listOwnedAccounts(userId);

        assertThat(calls.get()).isEqualTo(1);
        assertThat(requestMethod.get()).isEqualTo("GET");
        assertThat(requestPath.get()).isEqualTo("/internal/finance/accounts");
        assertThat(requestToken.get()).isEqualTo("secret");
        assertThat(requestUserId.get()).isEqualTo(userId.toString());
        assertThat(accounts).containsExactly(
                new FinanceAccountResult("acc-1", "PJ Principal", "PJ", "BRL"),
                new FinanceAccountResult("acc-2", "Pessoal", "PF", "BRL"));
    }

    @Test
    void shouldCreatePjAccountPostingName() throws Exception {
        UUID userId = UUID.randomUUID();
        status.set(201);
        responseBody.set("""
                {"message":"ok","data":{"id":"acc-9","name":"Minha PJ","type":"PJ","currency":"BRL"}}
                """);

        FinanceAccountResult account = client("secret").createPjAccount(userId, "Minha PJ");

        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestPath.get()).isEqualTo("/internal/finance/accounts");
        JsonNode body = objectMapper.readTree(requestBody.get());
        assertThat(body.get("name").asText()).isEqualTo("Minha PJ");
        assertThat(account).isEqualTo(new FinanceAccountResult("acc-9", "Minha PJ", "PJ", "BRL"));
    }

    @Test
    void shouldListIncomeCategories() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        responseBody.set("""
                {"data":[{"id":"%s","title":"Serviços","color":"#00AA88","defaultKey":"services"}]}
                """.formatted(categoryId));

        List<IncomeCategoryResult> categories = client("secret").listIncomeCategories(userId);

        assertThat(requestPath.get()).isEqualTo("/internal/finance/income-categories");
        assertThat(requestUserId.get()).isEqualTo(userId.toString());
        assertThat(categories).containsExactly(
                new IncomeCategoryResult(categoryId, "Serviços", "#00AA88", "services"));
    }

    @Test
    void shouldCreateIncomeSendingImportSourceBudgets() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        responseBody.set("""
                {"data":{"transactionId":"%s","created":false}}
                """.formatted(transactionId));
        LocalDate date = LocalDate.of(2026, 1, 9);

        IncomeTransactionResult result = client("secret").createIncome(userId, new CreateIncomeCommand(
                "acc-1", categoryId, new BigDecimal("25.50"), "Orçamento Proposta", date, "budget-1"));

        assertThat(requestMethod.get()).isEqualTo("POST");
        assertThat(requestPath.get()).isEqualTo("/internal/finance/transactions/income");
        JsonNode body = objectMapper.readTree(requestBody.get());
        assertThat(body.get("accountId").asText()).isEqualTo("acc-1");
        assertThat(body.get("categoryId").asText()).isEqualTo(categoryId.toString());
        assertThat(body.get("value").decimalValue()).isEqualByComparingTo("25.50");
        assertThat(body.get("title").asText()).isEqualTo("Orçamento Proposta");
        assertThat(body.get("executionDate").asText()).isEqualTo("2026-01-09");
        assertThat(body.get("importKey").asText()).isEqualTo("budget-1");
        assertThat(body.get("importSource").asText()).isEqualTo("BUDGETS");
        assertThat(result).isEqualTo(new IncomeTransactionResult(transactionId, false));
    }

    @Test
    void shouldFailClosedWhenInternalTokenIsBlank() {
        HttpFinancesClient client = client(" ");

        assertThatThrownBy(() -> client.listOwnedAccounts(UUID.randomUUID()))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.FinanceIntegrationException integration =
                            (CustomExceptions.FinanceIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(503);
                    assertThat(integration.getMessage()).isEqualTo("Serviço financeiro indisponível");
                });
        assertThat(calls.get()).isZero();
    }

    @Test
    void shouldMapInternalAuthFailureToBadGatewayWithoutLeakingBody() {
        status.set(403);
        responseBody.set("{\"message\":\"Invalid internal token\"}");

        assertThatThrownBy(() -> client("secret").listOwnedAccounts(UUID.randomUUID()))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.FinanceIntegrationException integration =
                            (CustomExceptions.FinanceIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(502);
                    assertThat(integration.getMessage()).doesNotContain("token");
                });
    }

    @Test
    void shouldMapFinancesPlanLimitToConflict() {
        status.set(402);
        responseBody.set("{\"message\":\"Limite de contas PJ do plano FREE atingido\"}");

        assertThatThrownBy(() -> client("secret").createPjAccount(UUID.randomUUID(), "PJ"))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.FinanceIntegrationException integration =
                            (CustomExceptions.FinanceIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(409);
                    assertThat(integration.getMessage()).contains("Limite de contas PJ");
                });
    }

    @Test
    void shouldPropagateValidationMessageForClientErrors() {
        status.set(400);
        responseBody.set("{\"message\":\"A conta de destino deve ser uma conta PJ própria\"}");

        assertThatThrownBy(() -> client("secret").createIncome(UUID.randomUUID(),
                new CreateIncomeCommand("acc", UUID.randomUUID(), new BigDecimal("10.00"),
                        "Titulo", LocalDate.now(), "key")))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.FinanceIntegrationException integration =
                            (CustomExceptions.FinanceIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(400);
                    assertThat(integration.getMessage()).contains("conta PJ própria");
                });
    }

    @Test
    void shouldHideInternalServerErrors() {
        status.set(500);
        responseBody.set("{\"message\":\"SQL detail: relation xyz\"}");

        assertThatThrownBy(() -> client("secret").listIncomeCategories(UUID.randomUUID()))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .satisfies(ex -> {
                    CustomExceptions.FinanceIntegrationException integration =
                            (CustomExceptions.FinanceIntegrationException) ex;
                    assertThat(integration.getStatus()).isEqualTo(502);
                    assertThat(integration.getMessage()).isEqualTo("Serviço financeiro indisponível");
                });
    }

    @Test
    void shouldMapMalformedSuccessResponseToBadGateway() {
        status.set(200);
        responseBody.set("{\"data\":{\"transactionId\":\"not-a-uuid\"}}");

        assertThatThrownBy(() -> client("secret").createIncome(UUID.randomUUID(),
                new CreateIncomeCommand("acc", UUID.randomUUID(), new BigDecimal("10.00"),
                        "Titulo", LocalDate.now(), "key")))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.FinanceIntegrationException) ex).getStatus())
                .isEqualTo(502);
    }

    @Test
    void shouldMapCommunicationFailureToServiceUnavailable() {
        String url = baseUrl();
        server.stop(0);
        server = null;
        HttpFinancesClient client = new HttpFinancesClient(objectMapper, url, "secret");

        assertThatThrownBy(() -> client.listOwnedAccounts(UUID.randomUUID()))
                .isInstanceOf(CustomExceptions.FinanceIntegrationException.class)
                .extracting(ex -> ((CustomExceptions.FinanceIntegrationException) ex).getStatus())
                .isEqualTo(503);
    }
}
