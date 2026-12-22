package com.edu.silva.assistant.service;

import com.edu.silva.assistant.client.FinancesAccessException;
import com.edu.silva.assistant.client.FinancesClient;
import com.edu.silva.assistant.client.FinancesUnavailableException;
import com.edu.silva.assistant.client.GroqClient;
import com.edu.silva.assistant.client.GroqClient.StreamResult;
import com.edu.silva.assistant.client.GroqClient.ToolCall;
import com.edu.silva.assistant.client.GroqException;
import com.edu.silva.assistant.web.ChatMessage;
import com.edu.silva.assistant.web.ChatRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter.DataWithMediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceCoverageTest {

    @Mock
    private FinancesClient finances;
    @Mock
    private GroqClient groq;
    @Mock
    private PromptBuilder prompts;
    @Mock
    private QuotaService quota;

    private final ObjectMapper mapper = new ObjectMapper();
    private ChatService service;
    private ChatRequest request;
    private ObjectNode snapshot;

    @BeforeEach
    void setUp() {
        service = new ChatService(finances, groq, prompts, mapper, quota);
        request = new ChatRequest(List.of(new ChatMessage("user", "oi")), "acc-1", "2026-12", "pt-BR");
        snapshot = mapper.createObjectNode().put("month", "2026-12");
        lenient().when(groq.configured()).thenReturn(true);
        lenient().when(finances.snapshot(any(), any(), any())).thenReturn(snapshot);
        lenient().when(prompts.build(any(), any())).thenAnswer(invocation ->
                new ArrayList<>(List.of(Map.<String, Object>of("role", "user", "content", "oi"))));
    }

    private void respond(String userId, RecordingEmitter emitter) {
        ReflectionTestUtils.invokeMethod(service, "respond", userId, request, emitter);
    }

    private void assertErrorEvent(RecordingEmitter emitter, String messageFragment) {
        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events)
                .anyMatch(frame -> frame.contains("event:error") && frame.contains(messageFragment));
    }

    private void awaitCompletion(RecordingEmitter emitter) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!emitter.completed && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(emitter.completed).isTrue();
    }

    @Test
    void shouldCompleteSuccessfulStreamAndEmitMetaDeltaAndDoneEvents() {
        when(groq.stream(anyList(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(2);
            onDelta.accept("olá");
            onDelta.accept(" mundo");
            return new StreamResult("model-x", 15, List.of());
        });
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events).hasSize(4);
        assertThat(emitter.events.get(0))
                .contains("event:meta")
                .contains("\"accountId\":\"acc-1\"")
                .contains("\"month\":\"2026-12\"");
        assertThat(emitter.events.get(1))
                .contains("event:delta")
                .contains("\"text\":\"olá\"");
        assertThat(emitter.events.get(2))
                .contains("event:delta")
                .contains("\"text\":\" mundo\"");
        assertThat(emitter.events.get(3))
                .contains("event:done")
                .contains("\"model\":\"model-x\"")
                .contains("\"tokens\":15");
        verify(finances).snapshot("user-1", "acc-1", "2026-12");
        verify(prompts).build(snapshot, request);
        verify(groq).stream(anyList(), argThat(tools -> tools != null && tools.size() == 2), any());
        verify(quota, never()).release(anyString());
    }

    @Test
    void shouldEmitDoneWithEmptyModelAndZeroTokens() {
        when(groq.stream(anyList(), any(), any())).thenReturn(new StreamResult(null, 0, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events).hasSize(2);
        assertThat(emitter.events.get(1))
                .contains("event:done")
                .contains("\"model\":\"\"")
                .contains("\"tokens\":0");
        verify(quota, never()).release(anyString());
    }

    @Test
    void shouldReportNotConfiguredAndReleaseQuota() {
        when(groq.configured()).thenReturn(false);
        RecordingEmitter emitter = new RecordingEmitter();

        assertThat(service.configured()).isFalse();
        respond("user-1", emitter);

        assertErrorEvent(emitter, "O assistente ainda não está configurado (GROQ_API_KEY ausente).");
        verify(finances, never()).snapshot(any(), any(), any());
        verify(groq, never()).stream(anyList(), any(), any());
        verify(quota).release("user-1");
    }

    @Test
    void shouldReportFinancesAccessDeniedAndReleaseQuota() {
        when(finances.snapshot(any(), any(), any())).thenThrow(new FinancesAccessException("denied"));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertErrorEvent(emitter, "Sem acesso a esta conta financeira.");
        verify(quota).release("user-1");
    }

    @Test
    void shouldReportFinancesUnavailableAndReleaseQuota() {
        when(finances.snapshot(any(), any(), any())).thenThrow(new FinancesUnavailableException(503));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertErrorEvent(emitter, "Os dados financeiros estão indisponíveis agora. Tente novamente.");
        verify(quota).release("user-1");
    }

    @Test
    void shouldMapGroqAndUnexpectedErrorsAndReleaseQuota() {
        when(groq.stream(anyList(), any(), any())).thenThrow(
                new GroqException(429, "rate"),
                new GroqException(401, "unauthorized"),
                new GroqException(403, "forbidden"),
                new GroqException(500, "server"),
                new IllegalStateException("boom"));

        RecordingEmitter rateLimited = new RecordingEmitter();
        respond("user-1", rateLimited);
        assertErrorEvent(rateLimited, "O limite do provedor de IA foi atingido. Tente novamente mais tarde.");
        assertThat(rateLimited.events).hasSize(2);

        RecordingEmitter unauthorized = new RecordingEmitter();
        respond("user-1", unauthorized);
        assertErrorEvent(unauthorized, "O assistente está com a configuração do provedor inválida.");

        RecordingEmitter forbidden = new RecordingEmitter();
        respond("user-1", forbidden);
        assertErrorEvent(forbidden, "O assistente está com a configuração do provedor inválida.");

        RecordingEmitter serverError = new RecordingEmitter();
        respond("user-1", serverError);
        assertErrorEvent(serverError, "Não consegui falar com o provedor de IA agora.");

        RecordingEmitter unexpected = new RecordingEmitter();
        respond("user-1", unexpected);
        assertErrorEvent(unexpected, "Não consegui responder agora. Tente novamente.");

        verify(quota, times(5)).release("user-1");
    }

    @Test
    void shouldNotRefundQuotaWhenFailureHappensAfterTokensWereConsumed() {
        when(finances.reports("user-1", "acc-1", 6)).thenReturn(mapper.createObjectNode().put("ok", true));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 7,
                        List.of(new ToolCall("id-1", "resumo_mensal", "{\"months\":6}"))))
                .thenThrow(new GroqException(500, "boom"));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertErrorEvent(emitter, "Não consegui falar com o provedor de IA agora.");
        verify(finances).reports("user-1", "acc-1", 6);
        verify(quota, never()).release(anyString());
    }

    @Test
    void shouldStopStreamingAndReleaseQuotaWhenClientDisconnects() {
        RecordingEmitter emitter = new RecordingEmitter();
        emitter.failOnSend = true;

        respond("user-1", emitter);

        assertThat(emitter.events).isEmpty();
        assertThat(emitter.completed).isFalse();
        verify(finances).snapshot("user-1", "acc-1", "2026-12");
        verify(groq, never()).stream(anyList(), any(), any());
        verify(quota).release("user-1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldExecuteTransactionsToolClampingLimitToFifty() {
        when(finances.transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "Mercado", 50))
                .thenReturn(mapper.createObjectNode().put("ok", true));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 5, List.of(new ToolCall("call-1", "consultar_lancamentos",
                        "{\"from\":\"2026-01-01\",\"to\":\"2026-01-31\",\"category\":\"Mercado\",\"limit\":100}"))))
                .thenReturn(new StreamResult("m", 3, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"model\":\"m\"")
                .contains("\"tokens\":8");
        verify(finances).transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), "Mercado", 50);
        ArgumentCaptor<List<Map<String, Object>>> messagesCaptor = ArgumentCaptor.forClass(List.class);
        verify(groq, times(2)).stream(messagesCaptor.capture(), any(), any());
        List<Map<String, Object>> secondRound = messagesCaptor.getAllValues().get(1);
        assertThat(secondRound).hasSize(3);
        assertThat(secondRound.get(1))
                .containsEntry("role", "assistant")
                .containsEntry("content", "");
        List<Map<String, Object>> toolCalls = (List<Map<String, Object>>) secondRound.get(1).get("tool_calls");
        assertThat(toolCalls).hasSize(1);
        assertThat(toolCalls.get(0)).containsEntry("id", "call-1").containsEntry("type", "function");
        assertThat(secondRound.get(2))
                .containsEntry("role", "tool")
                .containsEntry("tool_call_id", "call-1")
                .containsEntry("name", "consultar_lancamentos")
                .containsEntry("content", "{\"ok\":true}");
        verify(quota, never()).release(anyString());
    }

    @Test
    void shouldUseDefaultTransactionsArguments() {
        when(finances.transactions("user-1", "acc-1",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), null, 25))
                .thenReturn(mapper.createObjectNode().put("ok", true));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 2, List.of(new ToolCall("call-1", "consultar_lancamentos",
                        "{\"from\":\"2026-03-01\",\"to\":\"2026-03-31\"}"))))
                .thenReturn(new StreamResult("m", 1, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        verify(finances).transactions("user-1", "acc-1",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), null, 25);
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"tokens\":3");
    }

    @Test
    void shouldClampToolArgumentsAndExecuteMultipleToolsInSameRound() {
        when(finances.transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2), null, 1))
                .thenReturn(mapper.createObjectNode().put("a", 1));
        when(finances.reports("user-1", "acc-1", 12)).thenReturn(mapper.createObjectNode().put("b", 12));
        when(finances.reports("user-1", "acc-1", 6)).thenReturn(mapper.createObjectNode().put("b", 6));
        when(finances.reports("user-1", "acc-1", 3)).thenReturn(mapper.createObjectNode().put("b", 3));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 10, List.of(
                        new ToolCall("t1", "consultar_lancamentos",
                                "{\"from\":\"2026-01-01\",\"to\":\"2026-01-02\",\"limit\":0}"),
                        new ToolCall("t2", "resumo_mensal", "{\"months\":99}"),
                        new ToolCall("t3", "resumo_mensal", "{}"),
                        new ToolCall("t4", "resumo_mensal", "{\"months\":1}"))))
                .thenReturn(new StreamResult("m", 2, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        verify(finances).transactions("user-1", "acc-1",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2), null, 1);
        verify(finances).reports("user-1", "acc-1", 12);
        verify(finances).reports("user-1", "acc-1", 6);
        verify(finances).reports("user-1", "acc-1", 3);
        verify(groq, times(2)).stream(anyList(), any(), any());
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"tokens\":12");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnErrorForUnknownTool() {
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 1, List.of(new ToolCall("u1", "desconhecida", "{}"))))
                .thenReturn(new StreamResult("m", 1, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        ArgumentCaptor<List<Map<String, Object>>> messagesCaptor = ArgumentCaptor.forClass(List.class);
        verify(groq, times(2)).stream(messagesCaptor.capture(), any(), any());
        List<Map<String, Object>> secondRound = messagesCaptor.getAllValues().get(1);
        assertThat(secondRound).hasSize(3);
        assertThat(secondRound.get(2))
                .containsEntry("role", "tool")
                .containsEntry("content", "{\"error\":\"ferramenta desconhecida\"}");
        verify(finances, never()).transactions(any(), any(), any(), any(), any(), anyInt());
        verify(finances, never()).reports(any(), any(), anyInt());
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"tokens\":2");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnAccessErrorForToolWhenFinancesDeniesAccess() {
        when(finances.reports("user-1", "acc-1", 6)).thenThrow(new FinancesAccessException("denied"));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 4, List.of(new ToolCall("id-1", "resumo_mensal", "{}"))))
                .thenReturn(new StreamResult("m", 1, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        ArgumentCaptor<List<Map<String, Object>>> messagesCaptor = ArgumentCaptor.forClass(List.class);
        verify(groq, times(2)).stream(messagesCaptor.capture(), any(), any());
        List<Map<String, Object>> secondRound = messagesCaptor.getAllValues().get(1);
        assertThat(secondRound).hasSize(3);
        assertThat(secondRound.get(2))
                .containsEntry("role", "tool")
                .containsEntry("content", "{\"error\":\"sem acesso a esta conta\"}");
        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events.get(emitter.events.size() - 1)).contains("event:done");
        verify(quota, never()).release(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnGenericErrorForUnavailableOrInvalidToolArguments() {
        when(finances.reports("user-1", "acc-1", 6)).thenThrow(new FinancesUnavailableException(503));
        when(groq.stream(anyList(), any(), any()))
                .thenReturn(new StreamResult("m", 6, List.of(
                        new ToolCall("id-1", "resumo_mensal", "{\"months\":6}"),
                        new ToolCall("id-2", "consultar_lancamentos", "{}"))))
                .thenReturn(new StreamResult("m", 1, List.of()));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        ArgumentCaptor<List<Map<String, Object>>> messagesCaptor = ArgumentCaptor.forClass(List.class);
        verify(groq, times(2)).stream(messagesCaptor.capture(), any(), any());
        List<Map<String, Object>> secondRound = messagesCaptor.getAllValues().get(1);
        assertThat(secondRound).hasSize(4);
        assertThat(secondRound.get(2))
                .containsEntry("role", "tool")
                .containsEntry("content", "{\"error\":\"não foi possível consultar os dados\"}");
        assertThat(secondRound.get(3))
                .containsEntry("role", "tool")
                .containsEntry("content", "{\"error\":\"não foi possível consultar os dados\"}");
        verify(finances, never()).transactions(any(), any(), any(), any(), any(), anyInt());
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"tokens\":7");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldIgnoreToolCallsOnFinalRound() {
        when(finances.reports("user-1", "acc-1", 6)).thenReturn(mapper.createObjectNode().put("ok", true));
        ToolCall toolCall = new ToolCall("id-1", "resumo_mensal", "{}");
        when(groq.stream(anyList(), any(), any())).thenReturn(
                new StreamResult("m", 4, List.of(toolCall)),
                new StreamResult("m", 5, List.of(toolCall)),
                new StreamResult("m", 6, List.of(toolCall)));
        RecordingEmitter emitter = new RecordingEmitter();

        respond("user-1", emitter);

        verify(finances, times(2)).reports("user-1", "acc-1", 6);
        ArgumentCaptor<List<Map<String, Object>>> toolsCaptor = ArgumentCaptor.forClass(List.class);
        verify(groq, times(3)).stream(anyList(), toolsCaptor.capture(), any());
        assertThat(toolsCaptor.getAllValues().get(0)).hasSize(2);
        assertThat(toolsCaptor.getAllValues().get(1)).hasSize(2);
        assertThat((Object) toolsCaptor.getAllValues().get(2)).isNull();
        assertThat(emitter.completed).isTrue();
        assertThat(emitter.events.get(emitter.events.size() - 1))
                .contains("event:done")
                .contains("\"tokens\":15");
        verify(quota, never()).release(anyString());
    }

    @Test
    void shouldRegisterCallbacksAndStreamAsynchronously() throws InterruptedException {
        when(groq.stream(anyList(), any(), any())).thenAnswer(invocation -> {
            Consumer<String> onDelta = invocation.getArgument(2);
            onDelta.accept("ok");
            return new StreamResult("m", 1, List.of());
        });
        RecordingEmitter emitter = new RecordingEmitter();

        service.stream("user-1", request, emitter);
        awaitCompletion(emitter);

        assertThat(emitter.timeoutCallback).isNotNull();
        assertThat(emitter.errorCallback).isNotNull();
        assertThat(emitter.events).anyMatch(frame -> frame.contains("event:meta"));
        assertThat(emitter.events).anyMatch(frame -> frame.contains("event:delta"));
        assertThat(emitter.events).anyMatch(frame -> frame.contains("event:done"));

        emitter.completed = false;
        emitter.timeoutCallback.run();
        assertThat(emitter.completed).isTrue();
        emitter.errorCallback.accept(new RuntimeException("sse error"));
    }

    @Test
    void shouldReportConfiguredAndEmitterTimeout() {
        assertThat(ChatService.emitterTimeoutMs()).isEqualTo(240_000L);
        assertThat(service.configured()).isTrue();
    }

    private static final class RecordingEmitter extends SseEmitter {
        private final List<String> events = new CopyOnWriteArrayList<>();
        private volatile boolean completed;
        private volatile Runnable timeoutCallback;
        private volatile Consumer<Throwable> errorCallback;
        private volatile boolean failOnSend;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (failOnSend) {
                throw new IOException("disconnected");
            }
            StringBuilder frame = new StringBuilder();
            for (DataWithMediaType item : builder.build()) {
                frame.append(item.getData());
            }
            events.add(frame.toString());
        }

        @Override
        public void complete() {
            completed = true;
        }

        @Override
        public void onTimeout(Runnable callback) {
            timeoutCallback = callback;
        }

        @Override
        public void onError(Consumer<Throwable> callback) {
            errorCallback = callback;
        }
    }
}
