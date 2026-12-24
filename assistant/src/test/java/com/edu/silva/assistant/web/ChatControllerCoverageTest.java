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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatControllerCoverageTest {

    @Mock
    private ChatService chatService;
    @Mock
    private QuotaService quota;
    @InjectMocks
    private ChatController controller;

    private final ChatRequest userRequest = new ChatRequest(
            List.of(new ChatMessage("user", "oi")), "acc-1", null, "pt-BR");

    private void assertStatus(ResponseStatusException ex, HttpStatus status, String reason) {
        assertThat(ex.getStatusCode()).isEqualTo(status);
        assertThat(ex.getReason()).isEqualTo(reason);
    }

    @Test
    void shouldRejectMissingOrBlankUserIdBeforeAnyOtherCheck() {
        assertThatThrownBy(() -> controller.chat(userRequest, null, "ADMIN", "FINANCES"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertStatus(ex, HttpStatus.UNAUTHORIZED, "X-User-ID is required"));
        assertThatThrownBy(() -> controller.chat(userRequest, "   ", "ADMIN", "FINANCES"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertStatus(ex, HttpStatus.UNAUTHORIZED, "X-User-ID is required"));

        verifyNoInteractions(chatService, quota);
    }

    @Test
    void shouldRejectMissingOrWrongScope() {
        for (String scope : Arrays.asList(null, "", "BUDGETS", "FINANCE")) {
            assertThatThrownBy(() -> controller.chat(userRequest, "user-1", "ADMIN", scope))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            ex -> assertStatus(ex, HttpStatus.FORBIDDEN,
                                    "Assistant is only available for FINANCES"));
        }

        verifyNoInteractions(chatService, quota);
    }

    @Test
    void shouldRejectMissingOrNonAdminRoles() {
        for (String roles : Arrays.asList(null, "", "   ", "FINANCES", "BUDGETS,STUDY", "ADMINISTRATOR")) {
            assertThatThrownBy(() -> controller.chat(userRequest, "user-1", roles, "FINANCES"))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            ex -> assertStatus(ex, HttpStatus.FORBIDDEN,
                                    "Assistant is only available for ADMIN users"));
        }

        verifyNoInteractions(chatService, quota);
    }

    @Test
    void shouldRejectWhenLastMessageIsNotFromUser() {
        ChatRequest request = new ChatRequest(
                List.of(new ChatMessage("user", "oi"), new ChatMessage("assistant", "resposta")),
                "acc-1", null, "pt-BR");

        assertThatThrownBy(() -> controller.chat(request, "user-1", "ADMIN", "FINANCES"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertStatus(ex, HttpStatus.BAD_REQUEST, "The last message must be from the user"));

        verifyNoInteractions(chatService, quota);
    }

    @Test
    void shouldCreateEmitterAndStartStreamingWhenAuthorized() {
        when(chatService.configured()).thenReturn(true);
        when(quota.tryAcquire("user-1")).thenReturn(true);

        SseEmitter emitter = controller.chat(userRequest, "user-1", "ADMIN", "FINANCES");

        assertThat(emitter).isNotNull();
        assertThat(emitter.getTimeout()).isEqualTo(240_000L);
        verify(quota).tryAcquire("user-1");
        verify(chatService).stream("user-1", userRequest, emitter);
    }

    @Test
    void shouldAcceptFinancesScopeCaseInsensitively() {
        when(chatService.configured()).thenReturn(true);
        when(quota.tryAcquire("user-1")).thenReturn(true);

        SseEmitter emitter = controller.chat(userRequest, "user-1", "FINANCES, ADMIN", "finances");

        assertThat(emitter).isNotNull();
        verify(chatService).stream("user-1", userRequest, emitter);
    }
}
