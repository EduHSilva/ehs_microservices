package com.edu.silva.assistant.service;

import com.edu.silva.assistant.client.FinancesClient;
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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private FinancesClient finances;
    @Mock
    private GroqClient groq;
    @Mock
    private PromptBuilder prompts;
    @Mock
    private QuotaService quota;
    @Mock
    private SseEmitter emitter;

    private final ObjectMapper mapper = new ObjectMapper();
    private ChatService service;
    private ChatRequest request;

    @BeforeEach
    void setUp() {
        service = new ChatService(finances, groq, prompts, mapper, quota);
        request = new ChatRequest(List.of(new ChatMessage("user", "oi")), "acc-1", null, "pt-BR");
        ObjectNode snapshot = mapper.createObjectNode().put("month", "2026-12");
        lenient().when(groq.configured()).thenReturn(true);
        lenient().when(finances.snapshot(any(), any(), any())).thenReturn(snapshot);
        lenient().when(prompts.build(any(), any())).thenReturn(new ArrayList<>(List.of(Map.of("role", "user", "content", "oi"))));
        lenient().when(finances.reports(any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(mapper.createObjectNode().put("ok", true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDisableToolsOnFinalRoundSoToolCallsAreNotDiscarded() {
        StreamResult withTool = new StreamResult("m", 10,
                List.of(new ToolCall("id-1", "resumo_mensal", "{}")));
        when(groq.stream(anyList(), any(), any())).thenReturn(withTool, withTool, new StreamResult("m", 5, List.of()));

        ReflectionTestUtils.invokeMethod(service, "respond", "user-1", request, emitter);

        ArgumentCaptor<List<Map<String, Object>>> tools = ArgumentCaptor.forClass(List.class);
        verify(groq, times(3)).stream(anyList(), tools.capture(), any());
        assertThat(tools.getAllValues().get(0)).isNotEmpty();
        assertThat(tools.getAllValues().get(1)).isNotEmpty();
        assertThat(tools.getAllValues().get(2)).isNull();
        verify(emitter).complete();
    }

    @Test
    void shouldRefundQuotaWhenRequestFailsBeforeAnyToken() {
        when(groq.stream(anyList(), any(), any())).thenThrow(new GroqException(500, "boom"));

        ReflectionTestUtils.invokeMethod(service, "respond", "user-1", request, emitter);

        verify(quota).release("user-1");
    }
}
