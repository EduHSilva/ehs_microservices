package com.edu.silva.assistant.service;

import com.edu.silva.assistant.web.ChatMessage;
import com.edu.silva.assistant.web.ChatRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class PromptBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final PromptBuilder builder = new PromptBuilder(mapper);

    private ChatRequest request(List<ChatMessage> messages, String locale) {
        return new ChatRequest(messages, "acc-1", "2026-12", locale);
    }

    private ObjectNode snapshot(String generatedAt) {
        ObjectNode node = mapper.createObjectNode().put("month", "2026-12").put("cash", 100.5);
        if (generatedAt != null) {
            node.put("generatedAt", generatedAt);
        }
        return node;
    }

    @Test
    void shouldBuildPortuguesePromptWithSnapshotContext() {
        ChatRequest request = request(List.of(new ChatMessage("user", "Quanto gastei?")), null);

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T02:00:00Z"), request);

        assertThat(messages).hasSize(3);
        assertThat(messages.get(0)).containsEntry("role", "system");
        assertThat((String) messages.get(0).get("content"))
                .contains("Você é o assistente do EHS Finanças")
                .contains("Responda em português do Brasil");
        assertThat(messages.get(1)).containsEntry("role", "system");
        assertThat((String) messages.get(1).get("content"))
                .startsWith("DADOS DO USUÁRIO (retrato somente leitura; hoje é 2026-12-15):")
                .contains("\"month\":\"2026-12\"")
                .contains("\"cash\":100.5")
                .endsWith("Use consultar_lancamentos / resumo_mensal para o que não estiver acima.");
        assertThat(messages.get(2))
                .containsEntry("role", "user")
                .containsEntry("content", "Quanto gastei?");
    }

    @Test
    void shouldBuildEnglishPromptWhenLocaleStartsWithEn() {
        ChatRequest request = request(List.of(new ChatMessage("user", "How much?")), "EN-us");

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T23:59:00Z"), request);

        assertThat((String) messages.get(0).get("content"))
                .contains("You are the EHS Finances assistant")
                .contains("Answer in English");
        assertThat((String) messages.get(1).get("content"))
                .startsWith("USER DATA (read-only snapshot; today is 2026-12-15):")
                .endsWith("Use consultar_lancamentos / resumo_mensal for anything not covered above.");
        assertThat(messages.get(2)).containsEntry("role", "user").containsEntry("content", "How much?");
    }

    @Test
    void shouldHandleMissingOrInvalidGeneratedAt() {
        ChatRequest request = request(List.of(new ChatMessage("user", "oi")), "pt-BR");

        List<Map<String, Object>> withoutTimestamp = builder.build(snapshot(null), request);
        List<Map<String, Object>> invalidTimestamp = builder.build(snapshot("not-a-timestamp"), request);

        assertThat((String) withoutTimestamp.get(1).get("content"))
                .startsWith("DADOS DO USUÁRIO (retrato somente leitura; hoje é ):");
        assertThat((String) invalidTimestamp.get(1).get("content"))
                .startsWith("DADOS DO USUÁRIO (retrato somente leitura; hoje é ):");
    }

    @Test
    void shouldKeepOnlyLastEightHistoryMessagesInOrder() {
        List<ChatMessage> history = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            history.add(new ChatMessage(i % 2 == 0 ? "user" : "assistant", "msg-" + i));
        }
        ChatRequest request = request(history, null);

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T00:00:00Z"), request);

        assertThat(messages).hasSize(10);
        for (int i = 0; i < 8; i++) {
            Map<String, Object> message = messages.get(i + 2);
            assertThat(message).containsEntry("content", "msg-" + (i + 2));
            assertThat(message).containsEntry("role", (i + 2) % 2 == 0 ? "user" : "assistant");
        }
    }

    @Test
    void shouldSkipNullAndBlankHistoryMessages() {
        List<ChatMessage> history = Arrays.asList(
                null,
                new ChatMessage("user", "   "),
                new ChatMessage("assistant", "ok"),
                new ChatMessage("user", null));
        ChatRequest request = request(history, null);

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T00:00:00Z"), request);

        assertThat(messages).hasSize(3);
        assertThat(messages.get(2)).containsEntry("role", "assistant").containsEntry("content", "ok");
    }

    @Test
    void shouldStopAddingHistoryWhenCharacterLimitIsExceeded() {
        List<ChatMessage> history = List.of(
                new ChatMessage("user", "a".repeat(4000)),
                new ChatMessage("user", "b".repeat(5000)));
        ChatRequest request = request(history, null);

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T00:00:00Z"), request);

        assertThat(messages).hasSize(3);
        assertThat(messages.get(2)).containsEntry("content", "b".repeat(5000));
    }

    @Test
    void shouldAcceptHistoryExactlyAtCharacterLimit() {
        List<ChatMessage> history = List.of(
                new ChatMessage("user", "a".repeat(4000)),
                new ChatMessage("assistant", "b".repeat(4000)));
        ChatRequest request = request(history, null);

        List<Map<String, Object>> messages = builder.build(snapshot("2026-12-15T00:00:00Z"), request);

        assertThat(messages).hasSize(4);
        assertThat(messages.get(2)).containsEntry("content", "a".repeat(4000));
        assertThat(messages.get(3)).containsEntry("content", "b".repeat(4000));
    }

    @Test
    void shouldHandleNullAndEmptyHistory() {
        List<Map<String, Object>> nullHistory = builder.build(snapshot("2026-12-15T00:00:00Z"),
                request(null, null));
        List<Map<String, Object>> emptyHistory = builder.build(snapshot("2026-12-15T00:00:00Z"),
                request(List.of(), null));

        assertThat(nullHistory).hasSize(2);
        assertThat(emptyHistory).hasSize(2);
    }

    @Test
    void shouldFallBackToEmptyJsonWhenSerializationFails() throws Exception {
        ObjectMapper failingMapper = Mockito.mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any())).thenThrow(new RuntimeException("boom"));
        PromptBuilder failingBuilder = new PromptBuilder(failingMapper);

        List<Map<String, Object>> messages = failingBuilder.build(snapshot("2026-12-15T00:00:00Z"),
                request(List.of(new ChatMessage("user", "oi")), "pt-BR"));

        assertThat((String) messages.get(1).get("content"))
                .contains("DADOS DO USUÁRIO")
                .contains("\n{}\n")
                .endsWith("Use consultar_lancamentos / resumo_mensal para o que não estiver acima.");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldExposeReadOnlyToolSchemas() {
        List<Map<String, Object>> tools = PromptBuilder.tools();

        assertThat(tools).hasSize(2);
        assertThat(tools.get(0)).containsEntry("type", "function");
        Map<String, Object> transactions = (Map<String, Object>) tools.get(0).get("function");
        assertThat(transactions).containsEntry("name", "consultar_lancamentos");
        Map<String, Object> transactionParameters = (Map<String, Object>) transactions.get("parameters");
        assertThat(transactionParameters).containsEntry("type", "object");
        assertThat((List<String>) transactionParameters.get("required"))
                .containsExactly("from", "to");
        Map<String, Object> transactionProperties = (Map<String, Object>) transactionParameters.get("properties");
        assertThat(transactionProperties).containsKeys("from", "to", "category", "limit");

        Map<String, Object> reports = (Map<String, Object>) tools.get(1).get("function");
        assertThat(reports).containsEntry("name", "resumo_mensal");
        Map<String, Object> reportParameters = (Map<String, Object>) reports.get("parameters");
        Map<String, Object> reportProperties = (Map<String, Object>) reportParameters.get("properties");
        assertThat((Map<String, Object>) reportProperties.get("months"))
                .containsEntry("type", "integer");
    }
}
