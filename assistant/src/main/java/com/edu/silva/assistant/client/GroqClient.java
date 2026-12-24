package com.edu.silva.assistant.client;

import com.edu.silva.assistant.config.AssistantProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Cliente de streaming da API da Groq (compatível com OpenAI). O modelo principal
 * pode cair para o de fallback quando a cota estoura (429). Se o provedor recusar
 * ferramentas (400), tenta de novo sem elas em vez de derrubar a conversa.
 */
@Component
public class GroqClient {

    private static final Logger log = LoggerFactory.getLogger(GroqClient.class);
    private static final String CHAT_PATH = "/chat/completions";

    private final AssistantProperties properties;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    public GroqClient(AssistantProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    public boolean configured() {
        return properties.groq() != null && properties.groq().apiKey() != null
                && !properties.groq().apiKey().isBlank();
    }

    public StreamResult stream(List<Map<String, Object>> messages, List<Map<String, Object>> tools,
                               Consumer<String> onDelta) {
        if (!configured()) throw new GroqException(503, "GROQ_API_KEY is not configured");
        String primary = properties.groq().model();
        try {
            return call(primary, messages, tools, onDelta);
        } catch (GroqException ex) {
            if (ex.status() == 400 && tools != null && !tools.isEmpty() && mentionsTools(ex.getMessage())) {
                log.warn("Groq rejected tools (status={}); retrying without them", ex.status());
                return call(primary, messages, null, onDelta);
            }
            String fallback = properties.groq().fallbackModel();
            if (ex.retryable() && fallback != null && !fallback.isBlank() && !fallback.equals(primary)) {
                log.warn("Groq model {} returned {}; falling back to {}", primary, ex.status(), fallback);
                return call(fallback, messages, tools, onDelta);
            }
            throw ex;
        }
    }

    private StreamResult call(String model, List<Map<String, Object>> messages,
                              List<Map<String, Object>> tools, Consumer<String> onDelta) {
        try {
            ObjectNode payload = mapper.createObjectNode();
            payload.put("model", model);
            payload.put("stream", true);
            payload.put("temperature", 0.3);
            payload.put("max_completion_tokens", Math.max(128, properties.groq().maxOutputTokens()));
            payload.set("messages", mapper.valueToTree(messages));
            if (tools != null && !tools.isEmpty()) {
                payload.set("tools", mapper.valueToTree(tools));
                payload.put("tool_choice", "auto");
            }
            payload.putObject("stream_options").put("include_usage", true);

            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + CHAT_PATH))
                    .timeout(Duration.ofSeconds(70))
                    .header("Authorization", "Bearer " + properties.groq().apiKey())
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();

            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                String body;
                try (InputStream errorBody = response.body()) {
                    body = new String(errorBody.readNBytes(8192), StandardCharsets.UTF_8);
                }
                throw new GroqException(response.statusCode(), errorMessage(body));
            }
            return consume(model, response.body(), onDelta);
        } catch (GroqException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new GroqException(500, "Groq request interrupted");
        } catch (Exception ex) {
            throw new GroqException(500, "Groq request failed: " + ex.getMessage());
        }
    }

    private StreamResult consume(String model, InputStream body, Consumer<String> onDelta) throws Exception {
        Map<Integer, PartialCall> calls = new TreeMap<>();
        int totalTokens = 0;
        String finishReason = null;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if (data.isEmpty()) continue;
                if ("[DONE]".equals(data)) break;

                JsonNode chunk = mapper.readTree(data);
                JsonNode usage = chunk.get("usage");
                if (usage != null && usage.isObject()) {
                    totalTokens = usage.path("total_tokens").asInt(totalTokens);
                }
                JsonNode choices = chunk.path("choices");
                if (!choices.isArray() || choices.isEmpty()) continue;

                JsonNode choice = choices.get(0);
                JsonNode finish = choice.get("finish_reason");
                if (finish != null && !finish.isNull()) finishReason = finish.asText();

                JsonNode delta = choice.path("delta");
                JsonNode content = delta.get("content");
                if (content != null && !content.isNull()) {
                    String text = content.asText();
                    if (!text.isEmpty()) onDelta.accept(text);
                }
                JsonNode toolCalls = delta.get("tool_calls");
                if (toolCalls != null && toolCalls.isArray()) {
                    for (JsonNode call : toolCalls) accumulate(calls, call);
                }
            }
        }

        List<ToolCall> toolCalls = new ArrayList<>();
        for (PartialCall partial : calls.values()) {
            if (partial.name != null && !partial.name.isBlank()) {
                toolCalls.add(new ToolCall(partial.id, partial.name, partial.arguments.toString()));
            }
        }
        log.info("assistant llm model={} tokens={} finish={} toolCalls={}",
                model, totalTokens, finishReason, toolCalls.size());
        return new StreamResult(model, totalTokens, toolCalls);
    }

    private static void accumulate(Map<Integer, PartialCall> calls, JsonNode delta) {
        int index = delta.path("index").asInt(0);
        PartialCall partial = calls.computeIfAbsent(index, key -> new PartialCall());
        JsonNode id = delta.get("id");
        if (id != null && !id.isNull()) partial.id = id.asText();
        JsonNode function = delta.get("function");
        if (function != null && function.isObject()) {
            JsonNode name = function.get("name");
            if (name != null && !name.isNull()) {
                partial.name = partial.name == null ? name.asText() : partial.name + name.asText();
            }
            JsonNode arguments = function.get("arguments");
            if (arguments != null && !arguments.isNull()) partial.arguments.append(arguments.asText());
        }
    }

    private String baseUrl() {
        String base = properties.groq().baseUrl();
        return base != null && !base.isBlank() ? base.replaceAll("/+$", "") : "https://api.groq.com/openai/v1";
    }

    private String errorMessage(String body) {
        try {
            String message = mapper.readTree(body).path("error").path("message").asText();
            return message.isBlank() ? "Groq request rejected" : message;
        } catch (Exception ex) {
            return "Groq request rejected";
        }
    }

    private static boolean mentionsTools(String message) {
        if (message == null) return false;
        String lower = message.toLowerCase();
        return lower.contains("tool") || lower.contains("function");
    }

    public record ToolCall(String id, String name, String arguments) {
    }

    public record StreamResult(String model, int totalTokens, List<ToolCall> toolCalls) {
    }

    private static final class PartialCall {
        private String id = "";
        private String name;
        private final StringBuilder arguments = new StringBuilder();
    }
}
