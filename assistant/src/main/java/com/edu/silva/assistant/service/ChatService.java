package com.edu.silva.assistant.service;

import com.edu.silva.assistant.client.FinancesAccessException;
import com.edu.silva.assistant.client.FinancesClient;
import com.edu.silva.assistant.client.FinancesUnavailableException;
import com.edu.silva.assistant.client.GroqClient;
import com.edu.silva.assistant.client.GroqClient.StreamResult;
import com.edu.silva.assistant.client.GroqClient.ToolCall;
import com.edu.silva.assistant.client.GroqException;
import com.edu.silva.assistant.web.ChatRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Orquestra a conversa: snapshot do {@code finances}, prompt, streaming da Groq e
 * no máximo duas rodadas de ferramentas de leitura. Nada é persistido.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final int MAX_TOOL_ROUNDS = 2;
    private static final long EMITTER_TIMEOUT_MS = 240_000L;

    private final FinancesClient finances;
    private final GroqClient groq;
    private final PromptBuilder prompts;
    private final ObjectMapper mapper;
    private final QuotaService quota;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public ChatService(FinancesClient finances, GroqClient groq, PromptBuilder prompts, ObjectMapper mapper,
                       QuotaService quota) {
        this.finances = finances;
        this.groq = groq;
        this.prompts = prompts;
        this.mapper = mapper;
        this.quota = quota;
    }

    public boolean configured() {
        return groq.configured();
    }

    public static long emitterTimeoutMs() {
        return EMITTER_TIMEOUT_MS;
    }

    public void stream(String userId, ChatRequest request, SseEmitter emitter) {
        emitter.onTimeout(emitter::complete);
        emitter.onError(error -> log.debug("assistant sse error: {}", error.toString()));
        executor.submit(() -> respond(userId, request, emitter));
    }

    private void respond(String userId, ChatRequest request, SseEmitter emitter) {
        long startedAt = System.currentTimeMillis();
        int tokens = 0;
        String model = null;
        boolean completed = false;
        try {
            if (!groq.configured()) {
                fail(emitter, "O assistente ainda não está configurado (GROQ_API_KEY ausente).");
                return;
            }
            JsonNode snapshot = finances.snapshot(userId, request.accountId(), request.month());
            List<Map<String, Object>> messages = prompts.build(snapshot, request);
            send(emitter, "meta", Map.of(
                    "accountId", request.accountId(),
                    "month", snapshot.path("month").asText("")));

            for (int round = 0; round <= MAX_TOOL_ROUNDS; round++) {
                boolean finalRound = round == MAX_TOOL_ROUNDS;
                StreamResult result = groq.stream(messages, finalRound ? null : PromptBuilder.tools(),
                        delta -> send(emitter, "delta", Map.of("text", delta)));
                tokens += result.totalTokens();
                if (model == null) model = result.model();
                if (result.toolCalls().isEmpty() || finalRound) break;
                messages.add(assistantToolCalls(result.toolCalls()));
                for (ToolCall call : result.toolCalls()) {
                    messages.add(toolResult(call, userId, request.accountId()));
                }
            }

            send(emitter, "done", Map.of("model", model == null ? "" : model, "tokens", tokens));
            completed = true;
            emitter.complete();
        } catch (SseSendException ex) {
            log.debug("assistant client disconnected before completion");
        } catch (FinancesAccessException ex) {
            fail(emitter, "Sem acesso a esta conta financeira.");
        } catch (FinancesUnavailableException ex) {
            log.warn("assistant finances unavailable: {}", ex.getMessage());
            fail(emitter, "Os dados financeiros estão indisponíveis agora. Tente novamente.");
        } catch (GroqException ex) {
            if (ex.status() == 429) {
                fail(emitter, "O limite do provedor de IA foi atingido. Tente novamente mais tarde.");
            } else if (ex.status() == 401 || ex.status() == 403) {
                log.error("assistant groq auth failed: {}", ex.getMessage());
                fail(emitter, "O assistente está com a configuração do provedor inválida.");
            } else {
                log.warn("assistant groq failed: status={} message={}", ex.status(), ex.getMessage());
                fail(emitter, "Não consegui falar com o provedor de IA agora.");
            }
        } catch (Exception ex) {
            log.error("assistant request failed", ex);
            fail(emitter, "Não consegui responder agora. Tente novamente.");
        } finally {
            if (!completed && tokens == 0) {
                quota.release(userId);
            }
            log.info("assistant request user={} account={} ms={} tokens={} model={}",
                    prefix(userId), prefix(request.accountId()),
                    System.currentTimeMillis() - startedAt, tokens, model);
        }
    }

    private Map<String, Object> toolResult(ToolCall call, String userId, String accountId) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "tool");
        message.put("tool_call_id", call.id());
        message.put("name", call.name());
        message.put("content", executeTool(call, userId, accountId));
        return message;
    }

    private String executeTool(ToolCall call, String userId, String accountId) {
        try {
            JsonNode args = call.arguments() == null || call.arguments().isBlank()
                    ? mapper.createObjectNode() : mapper.readTree(call.arguments());
            return switch (call.name()) {
                case "consultar_lancamentos" -> {
                    LocalDate from = LocalDate.parse(args.path("from").asText());
                    LocalDate to = LocalDate.parse(args.path("to").asText());
                    String category = args.hasNonNull("category") ? args.get("category").asText() : null;
                    int limit = Math.min(50, Math.max(1, args.path("limit").asInt(25)));
                    yield mapper.writeValueAsString(
                            finances.transactions(userId, accountId, from, to, category, limit));
                }
                case "resumo_mensal" -> {
                    int months = Math.min(12, Math.max(3, args.path("months").asInt(6)));
                    yield mapper.writeValueAsString(finances.reports(userId, accountId, months));
                }
                default -> "{\"error\":\"ferramenta desconhecida\"}";
            };
        } catch (FinancesAccessException ex) {
            return "{\"error\":\"sem acesso a esta conta\"}";
        } catch (Exception ex) {
            log.warn("assistant tool {} failed: {}", call.name(), ex.getMessage());
            return "{\"error\":\"não foi possível consultar os dados\"}";
        }
    }

    private static Map<String, Object> assistantToolCalls(List<ToolCall> calls) {
        List<Map<String, Object>> toolCalls = calls.stream()
                .map(call -> Map.<String, Object>of(
                        "id", call.id(),
                        "type", "function",
                        "function", Map.of("name", call.name(), "arguments", call.arguments())))
                .toList();
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", "");
        message.put("tool_calls", toolCalls);
        return message;
    }

    private void fail(SseEmitter emitter, String message) {
        try {
            send(emitter, "error", Map.of("message", message));
        } catch (SseSendException ignored) {
            // cliente já saiu
        }
        emitter.complete();
    }

    private void send(SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event)
                    .data(mapper.writeValueAsString(data), MediaType.TEXT_PLAIN));
        } catch (Exception ex) {
            throw new SseSendException();
        }
    }

    private static String prefix(String value) {
        if (value == null) return "";
        return value.length() <= 8 ? value : value.substring(0, 8);
    }

    private static final class SseSendException extends RuntimeException {
    }
}
