package com.edu.silva.assistant.web;

import com.edu.silva.assistant.service.ChatService;
import com.edu.silva.assistant.service.QuotaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatControllerTest {

    @Mock
    private ChatService chatService;
    @Mock
    private QuotaService quota;
    @InjectMocks
    private ChatController controller;

    private final ChatRequest request = new ChatRequest(
            List.of(new ChatMessage("user", "oi")), "acc-1", null, "pt-BR");

    @Test
    void shouldRejectWithoutConsumingQuotaWhenAssistantIsNotConfigured() {
        when(chatService.configured()).thenReturn(false);

        assertThatThrownBy(() -> controller.chat(request, "user-1", "ADMIN", "FINANCES"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verify(quota, never()).tryAcquire(anyString());
    }

    @Test
    void shouldRejectWhenQuotaExhausted() {
        when(chatService.configured()).thenReturn(true);
        when(quota.tryAcquire("user-1")).thenReturn(false);

        assertThatThrownBy(() -> controller.chat(request, "user-1", "ADMIN", "FINANCES"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verify(chatService, never()).stream(anyString(), any(), any());
    }
}
