package com.edu.silva.assistant.client;

import com.edu.silva.assistant.config.AssistantProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FinancesClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final Queue<ResponseSpec> responses = new ConcurrentLinkedQueue<>();

    private HttpServer server;
    private ExecutorService executor;
    private String baseUrl;
    private FinancesClient client;
    private volatile RecordedRequest lastRequest;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastRequest = new RecordedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestURI().getRawQuery(),
                    exchange.getRequestHeaders().getFirst("X-User-ID"),
                    exchange.getRequestHeaders().getFirst("X-Internal-Token"),
                    requestBody);
            ResponseSpec spec = responses.poll();
            if (spec == null) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
                return;
            }
            if (spec.arrived() != null) {
                spec.arrived().countDown();
            }
            if (spec.release() != null) {
                try {
                    spec.release().await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] responseBody = spec.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(spec.status(), responseBody.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(responseBody);
            }
        });
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = client("secret");
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    private FinancesClient client(String token) {
        return new FinancesClient(new AssistantProperties(null, baseUrl, token, null), mapper);
    }

    private void enqueue(int status, String body) {
        responses.add(new ResponseSpec(status, body, null, null));
    }

    private void enqueue(ResponseSpec spec) {
        responses.add(spec);
    }

    private Map<String, String> decodedQuery() {
        Map<String, String> result = new LinkedHashMap<>();
        String raw = lastRequest.rawQuery();
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            String key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8);
            String value = parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
            result.put(key, value);
        }
        return result;
    }

    @Test
    void shouldReturnSnapshotDataAndSendIdentityHeaders() {
        enqueue(200, "{\"data\":{\"month\":\"2026-12\",\"cash\":150.75}}");

        JsonNode result = client.snapshot("user-1", "acc-1", "2026-12");

        assertThat(result.path("month").asText()).isEqualTo("2026-12");
        assertThat(result.path("cash").asDouble()).isEqualTo(150.75);
        assertThat(lastRequest.method()).isEqualTo("GET");
        assertThat(lastRequest.path()).isEqualTo("/internal/assistant/snapshot");
        assertThat(lastRequest.userId()).isEqualTo("user-1");
        assertThat(lastRequest.token()).isEqualTo("secret");
        assertThat(lastRequest.body()).isEmpty();
        assertThat(decodedQuery())
                .containsEntry("accountId", "acc-1")
                .containsEntry("month", "2026-12")
                .hasSize(2);
    }

    @Test
    void shouldOmitBlankMonthAndSendEmptyTokenWhenMissing() {
        client = client(null);
        enqueue(200, "{\"data\":{\"ok\":true}}");

        JsonNode result = client.snapshot("user-2", "acc-2", "   ");

        assertThat(result.path("ok").asBoolean()).isTrue();
        assertThat(lastRequest.token()).isEmpty();
        assertThat(decodedQuery())
                .containsOnlyKeys("accountId")
                .containsEntry("accountId", "acc-2");
    }

    @Test
    void shouldCallTransactionsWithEncodedCategory() {
        enqueue(200, "{\"data\":{\"items\":[]}}");

        JsonNode result = client.transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "Alimentação & Mercado", 25);

        assertThat(result.path("items").isArray()).isTrue();
        assertThat(lastRequest.path()).isEqualTo("/internal/assistant/transactions");
        assertThat(decodedQuery())
                .containsEntry("accountId", "acc-1")
                .containsEntry("from", "2026-01-01")
                .containsEntry("to", "2026-01-31")
                .containsEntry("category", "Alimentação & Mercado")
                .containsEntry("limit", "25")
                .hasSize(5);
        assertThat(lastRequest.rawQuery()).contains("Alimenta%C3%A7%C3%A3o+%26+Mercado");
    }

    @Test
    void shouldOmitBlankCategoryInTransactions() {
        enqueue(200, "{\"data\":{}}");

        client.transactions("user-1", "acc-1",
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28), null, 10);

        assertThat(decodedQuery())
                .doesNotContainKey("category")
                .containsEntry("limit", "10")
                .hasSize(4);
    }

    @Test
    void shouldCallMonthlyReports() {
        enqueue(200, "{\"data\":{\"months\":[]}}");

        JsonNode result = client.reports("user-1", "acc-1", 9);

        assertThat(result.path("months").isArray()).isTrue();
        assertThat(lastRequest.path()).isEqualTo("/internal/assistant/reports");
        assertThat(lastRequest.userId()).isEqualTo("user-1");
        assertThat(lastRequest.token()).isEqualTo("secret");
        assertThat(decodedQuery())
                .containsEntry("accountId", "acc-1")
                .containsEntry("months", "9")
                .hasSize(2);
    }

    @Test
    void shouldMapUnauthorizedAndForbiddenToAccessException() {
        enqueue(401, "{}");
        enqueue(403, "{}");

        assertThatThrownBy(() -> client.snapshot("user-1", "acc-1", null))
                .isInstanceOf(FinancesAccessException.class)
                .hasMessage("finances access denied");
        assertThatThrownBy(() -> client.reports("user-1", "acc-1", 6))
                .isInstanceOf(FinancesAccessException.class)
                .hasMessage("finances access denied");
    }

    @Test
    void shouldMapErrorStatusesToUnavailableWithStatus() {
        enqueue(404, "{\"error\":\"not found\"}");
        enqueue(500, "{\"error\":\"boom\"}");

        assertThatThrownBy(() -> client.snapshot("user-1", "acc-1", null))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 404");
        assertThatThrownBy(() -> client.transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2), null, 1))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 500");
    }

    @Test
    void shouldTreatMissingOrNullDataAsUnavailable() {
        enqueue(200, "{\"ok\":true}");
        enqueue(200, "{\"data\":null}");

        assertThatThrownBy(() -> client.snapshot("user-1", "acc-1", null))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 200");
        assertThatThrownBy(() -> client.snapshot("user-1", "acc-1", null))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 200");
    }

    @Test
    void shouldTreatInvalidJsonAsUnavailable() {
        enqueue(200, "not-json");

        assertThatThrownBy(() -> client.reports("user-1", "acc-1", 6))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 500");
    }

    @Test
    void shouldTreatConnectionFailureAsUnavailable() throws IOException {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            unusedPort = socket.getLocalPort();
        }
        FinancesClient unreachable = new FinancesClient(
                new AssistantProperties(null, "http://127.0.0.1:" + unusedPort, "secret", null), mapper);

        assertThatThrownBy(() -> unreachable.snapshot("user-1", "acc-1", null))
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 500");
    }

    @Test
    void shouldRestoreInterruptFlagWhenRequestIsInterrupted() throws Exception {
        CountDownLatch arrived = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        enqueue(new ResponseSpec(200, "{\"data\":{\"ok\":true}}", arrived, release));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interrupted = new AtomicBoolean(false);
        Thread worker = new Thread(() -> {
            try {
                client.snapshot("user-1", "acc-1", null);
            } catch (Throwable t) {
                thrown.set(t);
                interrupted.set(Thread.currentThread().isInterrupted());
            }
        });
        worker.start();
        try {
            assertThat(arrived.await(5, TimeUnit.SECONDS)).isTrue();
            worker.interrupt();
            worker.join(5000);
        } finally {
            release.countDown();
        }

        assertThat(worker.isAlive()).isFalse();
        assertThat(thrown.get())
                .isInstanceOf(FinancesUnavailableException.class)
                .hasMessage("finances returned 500");
        assertThat(interrupted.get()).isTrue();
    }

    @Test
    void shouldBuildDefaultAndTrimmedUrls() {
        FinancesClient defaultClient = new FinancesClient(
                new AssistantProperties(null, null, null, null), mapper);
        FinancesClient blankClient = new FinancesClient(
                new AssistantProperties(null, "   ", null, null), mapper);
        FinancesClient trailingSlashClient = new FinancesClient(
                new AssistantProperties(null, "http://finances.local/", null, null), mapper);
        Map<String, String> query = new LinkedHashMap<>();
        query.put("accountId", "acc 1");
        query.put("month", "2026-12");

        String defaultUrl = ReflectionTestUtils.invokeMethod(defaultClient, "url",
                "/internal/assistant/snapshot", query);
        String blankUrl = ReflectionTestUtils.invokeMethod(blankClient, "url",
                "/internal/assistant/snapshot", query);
        String trimmedUrl = ReflectionTestUtils.invokeMethod(trailingSlashClient, "url",
                "/internal/assistant/snapshot", query);
        String noQueryUrl = ReflectionTestUtils.invokeMethod(trailingSlashClient, "url",
                "/internal/assistant/reports", new LinkedHashMap<String, String>());

        assertThat(defaultUrl)
                .isEqualTo("http://localhost:8989/internal/assistant/snapshot?accountId=acc+1&month=2026-12");
        assertThat(blankUrl).isEqualTo(defaultUrl);
        assertThat(trimmedUrl)
                .isEqualTo("http://finances.local/internal/assistant/snapshot?accountId=acc+1&month=2026-12");
        assertThat(noQueryUrl).isEqualTo("http://finances.local/internal/assistant/reports");
    }

    private record ResponseSpec(int status, String body, CountDownLatch arrived, CountDownLatch release) {
    }

    private record RecordedRequest(String method, String path, String rawQuery,
                                   String userId, String token, String body) {
    }
}
