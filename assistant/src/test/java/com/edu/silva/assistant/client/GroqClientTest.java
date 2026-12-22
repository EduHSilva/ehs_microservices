package com.edu.silva.assistant.client;

import com.edu.silva.assistant.config.AssistantProperties;
import com.edu.silva.assistant.client.GroqClient.StreamResult;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GroqClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final Queue<ResponseSpec> responses = new ConcurrentLinkedQueue<>();
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

    private HttpServer server;
    private ExecutorService executor;
    private String baseUrl;
    private GroqClient client;
    private String primaryModel;

    @BeforeEach
    void setUp() throws IOException {
        primaryModel = "main-model";
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new RecordedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Content-Type"),
                    exchange.getRequestHeaders().getFirst("Accept"),
                    requestBody));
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
            exchange.getResponseHeaders().add("Content-Type",
                    spec.status() == 200 ? "text/event-stream" : "application/json");
            exchange.sendResponseHeaders(spec.status(), responseBody.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(responseBody);
            }
        });
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, null, 512), mapper);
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

    private AssistantProperties properties(String apiKey, String url, String model,
                                           String fallbackModel, int maxOutputTokens) {
        return new AssistantProperties(
                new AssistantProperties.Groq(apiKey, url, model, fallbackModel, maxOutputTokens),
                null, null, null);
    }

    private void enqueue(int status, String body) {
        responses.add(new ResponseSpec(status, body, null, null));
    }

    private void enqueue(ResponseSpec spec) {
        responses.add(spec);
    }

    private List<Map<String, Object>> messages() {
        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(Map.<String, Object>of("role", "user", "content", "oi"));
        return messages;
    }

    private List<Map<String, Object>> tools() {
        return List.of(Map.<String, Object>of(
                "type", "function",
                "function", Map.<String, Object>of("name", "consultar_lancamentos")));
    }

    private String sse(Object... payloads) throws Exception {
        StringBuilder builder = new StringBuilder();
        for (Object payload : payloads) {
            builder.append("data: ").append(mapper.writeValueAsString(payload)).append("\n\n");
        }
        return builder.toString();
    }

    private Object contentChunk(String text) {
        return Map.<String, Object>of("choices", List.of(Map.<String, Object>of(
                "delta", Map.<String, Object>of("content", text))));
    }

    @Test
    void shouldStreamDeltasUsageAndAssembleToolCalls() throws Exception {
        Map<String, Object> firstToolChunk = Map.<String, Object>of("choices", List.of(Map.<String, Object>of(
                "delta", Map.<String, Object>of("tool_calls", List.of(Map.<String, Object>of(
                        "index", 0,
                        "id", "call_1",
                        "function", Map.<String, Object>of("name", "consultar_", "arguments", "{\"from\":")))))));
        Map<String, Object> secondToolChunk = Map.<String, Object>of("choices", List.of(Map.<String, Object>of(
                "delta", Map.<String, Object>of("tool_calls", List.of(Map.<String, Object>of(
                        "index", 0,
                        "function", Map.<String, Object>of(
                                "name", "lancamentos", "arguments", "\"2026-01-01\"}")))))));
        String body = sse(
                contentChunk("Olá"),
                contentChunk(" mundo"),
                firstToolChunk,
                secondToolChunk,
                Map.<String, Object>of("choices", List.of(Map.<String, Object>of(
                        "delta", Map.<String, Object>of(), "finish_reason", "tool_calls"))),
                Map.<String, Object>of("choices", List.of(),
                        "usage", Map.<String, Object>of("total_tokens", 42)))
                + "data: [DONE]\n\n";
        enqueue(200, body);
        List<String> deltas = new ArrayList<>();

        StreamResult result = client.stream(messages(), tools(), deltas::add);

        assertThat(client.configured()).isTrue();
        assertThat(deltas).containsExactly("Olá", " mundo");
        assertThat(result.model()).isEqualTo(primaryModel);
        assertThat(result.totalTokens()).isEqualTo(42);
        assertThat(result.toolCalls()).hasSize(1);
        GroqClient.ToolCall call = result.toolCalls().get(0);
        assertThat(call.id()).isEqualTo("call_1");
        assertThat(call.name()).isEqualTo("consultar_lancamentos");
        assertThat(call.arguments()).isEqualTo("{\"from\":\"2026-01-01\"}");

        assertThat(requests).hasSize(1);
        RecordedRequest request = requests.get(0);
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/chat/completions");
        assertThat(request.authorization()).isEqualTo("Bearer gsk-test");
        assertThat(request.contentType()).isEqualTo("application/json");
        assertThat(request.accept()).isEqualTo("text/event-stream");

        JsonNode payload = mapper.readTree(request.body());
        assertThat(payload.path("model").asText()).isEqualTo(primaryModel);
        assertThat(payload.path("stream").asBoolean()).isTrue();
        assertThat(payload.path("temperature").asDouble()).isEqualTo(0.3);
        assertThat(payload.path("max_completion_tokens").asInt()).isEqualTo(512);
        assertThat(payload.path("messages")).hasSize(1);
        assertThat(payload.path("messages").get(0).path("role").asText()).isEqualTo("user");
        assertThat(payload.path("messages").get(0).path("content").asText()).isEqualTo("oi");
        assertThat(payload.path("tools")).hasSize(1);
        assertThat(payload.path("tool_choice").asText()).isEqualTo("auto");
        assertThat(payload.path("stream_options").path("include_usage").asBoolean()).isTrue();
    }

    @Test
    void shouldClampMaxTokensAndOmitToolsWhenNoneProvided() throws Exception {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, null, 32), mapper);
        enqueue(200, "data: [DONE]\n\n");

        StreamResult result = client.stream(messages(), null, text -> {
        });

        assertThat(result.model()).isEqualTo(primaryModel);
        assertThat(result.totalTokens()).isZero();
        assertThat(result.toolCalls()).isEmpty();
        JsonNode payload = mapper.readTree(requests.get(0).body());
        assertThat(payload.path("max_completion_tokens").asInt()).isEqualTo(128);
        assertThat(payload.has("tools")).isFalse();
        assertThat(payload.has("tool_choice")).isFalse();
    }

    @Test
    void shouldIgnoreToolCallsWithoutName() throws Exception {
        Map<String, Object> incompleteCall = Map.<String, Object>of("choices", List.of(Map.<String, Object>of(
                "delta", Map.<String, Object>of("tool_calls", List.of(Map.<String, Object>of(
                        "index", 0,
                        "id", "call_missing_name",
                        "function", Map.<String, Object>of("arguments", "{}")))))));
        enqueue(200, sse(incompleteCall) + "data: [DONE]\n\n");

        StreamResult result = client.stream(messages(), null, text -> {
        });

        assertThat(result.toolCalls()).isEmpty();
    }

    @Test
    void shouldFallbackToSecondaryModelOn429() throws Exception {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, "fallback-model", 512), mapper);
        enqueue(429, "{\"error\":{\"message\":\"rate limited\"}}");
        enqueue(200, sse(contentChunk("ok")) + "data: [DONE]\n\n");
        List<String> deltas = new ArrayList<>();

        StreamResult result = client.stream(messages(), null, deltas::add);

        assertThat(deltas).containsExactly("ok");
        assertThat(result.model()).isEqualTo("fallback-model");
        assertThat(requests).hasSize(2);
        assertThat(mapper.readTree(requests.get(0).body()).path("model").asText()).isEqualTo(primaryModel);
        assertThat(mapper.readTree(requests.get(1).body()).path("model").asText()).isEqualTo("fallback-model");
    }

    @Test
    void shouldNotFallbackWhenFallbackIsSameAsPrimary() {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, primaryModel, 512), mapper);
        enqueue(429, "{\"error\":{\"message\":\"rate limited\"}}");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(429);
                    assertThat(ex.getMessage()).isEqualTo("rate limited");
                    assertThat(ex.retryable()).isTrue();
                });
        assertThat(requests).hasSize(1);
    }

    @Test
    void shouldNotFallbackWhenFallbackIsBlank() {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, "   ", 512), mapper);
        enqueue(429, "{\"error\":{\"message\":\"rate limited\"}}");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> assertThat(ex.status()).isEqualTo(429));
        assertThat(requests).hasSize(1);
    }

    @Test
    void shouldNotFallbackOnNon429Errors() {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, "fallback-model", 512), mapper);
        enqueue(500, "{\"error\":{\"message\":\"server down\"}}");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(500);
                    assertThat(ex.getMessage()).isEqualTo("server down");
                });
        assertThat(requests).hasSize(1);
    }

    @Test
    void shouldRetryWithoutToolsWhen400MentionsTools() throws Exception {
        enqueue(400, "{\"error\":{\"message\":\"tools are not supported by this model\"}}");
        enqueue(200, sse(contentChunk("ok")) + "data: [DONE]\n\n");
        List<String> deltas = new ArrayList<>();

        StreamResult result = client.stream(messages(), tools(), deltas::add);

        assertThat(deltas).containsExactly("ok");
        assertThat(result.model()).isEqualTo(primaryModel);
        assertThat(requests).hasSize(2);
        JsonNode firstPayload = mapper.readTree(requests.get(0).body());
        JsonNode secondPayload = mapper.readTree(requests.get(1).body());
        assertThat(firstPayload.has("tools")).isTrue();
        assertThat(firstPayload.path("tool_choice").asText()).isEqualTo("auto");
        assertThat(secondPayload.has("tools")).isFalse();
        assertThat(secondPayload.has("tool_choice")).isFalse();
        assertThat(secondPayload.path("model").asText()).isEqualTo(primaryModel);
    }

    @Test
    void shouldNotRetryToolsWhen400DoesNotMentionThem() {
        client = new GroqClient(properties("gsk-test", baseUrl, primaryModel, "fallback-model", 512), mapper);
        enqueue(400, "{\"error\":{\"message\":\"invalid api key\"}}");

        assertThatThrownBy(() -> client.stream(messages(), tools(), text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(400);
                    assertThat(ex.getMessage()).isEqualTo("invalid api key");
                });
        assertThat(requests).hasSize(1);
    }

    @Test
    void shouldNotRetryToolsWhenNoToolsWereSent() {
        enqueue(400, "{\"error\":{\"message\":\"tool use not allowed\"}}");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> assertThat(ex.status()).isEqualTo(400));
        assertThat(requests).hasSize(1);
    }

    @Test
    void shouldExtractErrorMessageFromJsonBody() {
        enqueue(401, "{\"error\":{\"message\":\"invalid api key\"}}");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(401);
                    assertThat(ex.getMessage()).isEqualTo("invalid api key");
                    assertThat(ex.retryable()).isFalse();
                });
    }

    @Test
    void shouldTruncateVeryLongErrorBody() {
        String hugeBody = "{\"error\":{\"padding\":\"" + "x".repeat(9000) + "\",\"message\":\"late\"}}";
        enqueue(500, hugeBody);

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(500);
                    assertThat(ex.getMessage()).isEqualTo("Groq request rejected");
                });
    }

    @Test
    void shouldUseGenericMessageForInvalidErrorBody() {
        enqueue(502, "upstream failure without json");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(502);
                    assertThat(ex.getMessage()).isEqualTo("Groq request rejected");
                });
    }

    @Test
    void shouldRejectWhenNotConfigured() {
        AssistantProperties nullGroq = new AssistantProperties(null, null, null, null);
        AssistantProperties nullKey = new AssistantProperties(
                new AssistantProperties.Groq(null, baseUrl, primaryModel, null, 512), null, null, null);
        AssistantProperties blankKey = new AssistantProperties(
                new AssistantProperties.Groq("   ", baseUrl, primaryModel, null, 512), null, null, null);

        for (AssistantProperties properties : List.of(nullGroq, nullKey, blankKey)) {
            GroqClient unconfigured = new GroqClient(properties, mapper);
            assertThat(unconfigured.configured()).isFalse();
            assertThatThrownBy(() -> unconfigured.stream(messages(), null, text -> {
            })).isInstanceOfSatisfying(GroqException.class, ex -> {
                assertThat(ex.status()).isEqualTo(503);
                assertThat(ex.getMessage()).isEqualTo("GROQ_API_KEY is not configured");
            });
        }
        assertThat(requests).isEmpty();
    }

    @Test
    void shouldWrapConnectionFailure() throws IOException {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            unusedPort = socket.getLocalPort();
        }
        GroqClient unreachable = new GroqClient(
                properties("gsk-test", "http://127.0.0.1:" + unusedPort, primaryModel, null, 512), mapper);

        assertThatThrownBy(() -> unreachable.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(500);
                    assertThat(ex.getMessage()).startsWith("Groq request failed");
                });
    }

    @Test
    void shouldWrapMalformedSsePayload() {
        enqueue(200, "data: not-json\n\n");

        assertThatThrownBy(() -> client.stream(messages(), null, text -> {
        }))
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(500);
                    assertThat(ex.getMessage()).startsWith("Groq request failed");
                });
    }

    @Test
    void shouldRestoreInterruptFlagWhenRequestIsInterrupted() throws Exception {
        CountDownLatch arrived = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        enqueue(new ResponseSpec(200, "data: [DONE]\n\n", arrived, release));
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interrupted = new AtomicBoolean(false);
        Thread worker = new Thread(() -> {
            try {
                client.stream(messages(), null, text -> {
                });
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
                .isInstanceOfSatisfying(GroqException.class, ex -> {
                    assertThat(ex.status()).isEqualTo(500);
                    assertThat(ex.getMessage()).isEqualTo("Groq request interrupted");
                });
        assertThat(interrupted.get()).isTrue();
    }

    @Test
    void shouldBuildBaseUrlWithDefaultAndTrimmedVariants() {
        GroqClient defaultClient = new GroqClient(
                properties("key", null, primaryModel, null, 512), mapper);
        GroqClient blankClient = new GroqClient(
                properties("key", "   ", primaryModel, null, 512), mapper);
        GroqClient trailingClient = new GroqClient(
                properties("key", "http://groq.local/v1///", primaryModel, null, 512), mapper);

        assertThat((String) ReflectionTestUtils.invokeMethod(defaultClient, "baseUrl"))
                .isEqualTo("https://api.groq.com/openai/v1");
        assertThat((String) ReflectionTestUtils.invokeMethod(blankClient, "baseUrl"))
                .isEqualTo("https://api.groq.com/openai/v1");
        assertThat((String) ReflectionTestUtils.invokeMethod(trailingClient, "baseUrl"))
                .isEqualTo("http://groq.local/v1");
    }

    private record ResponseSpec(int status, String body, CountDownLatch arrived, CountDownLatch release) {
    }

    private record RecordedRequest(String method, String path, String authorization,
                                   String contentType, String accept, String body) {
    }
}
