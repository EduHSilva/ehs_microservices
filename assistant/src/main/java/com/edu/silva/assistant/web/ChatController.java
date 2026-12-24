package com.edu.silva.assistant.web;

import com.edu.silva.assistant.service.ChatService;
import com.edu.silva.assistant.service.QuotaService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Arrays;

/**
 * Endpoint do widget. O gateway injeta {@code X-User-ID}, {@code X-User-Roles}
 * e {@code X-App-Scope}; nesta fase o assistente só atende usuários ADMIN do
 * app de finanças. O prefixo {@code /assistant} do caminho público é removido
 * pelo discovery locator do gateway.
 */
@RestController
public class ChatController {

    private static final String FINANCES_SCOPE = "FINANCES";
    private static final String ADMIN_ROLE = "ADMIN";

    private final ChatService chatService;
    private final QuotaService quota;

    public ChatController(ChatService chatService, QuotaService quota) {
        this.chatService = chatService;
        this.quota = quota;
    }

    @PostMapping(path = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@Valid @RequestBody ChatRequest request,
                           @RequestHeader(value = "X-User-ID", required = false) String userId,
                           @RequestHeader(value = "X-User-Roles", required = false) String roles,
                           @RequestHeader(value = "X-App-Scope", required = false) String appScope) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "X-User-ID is required");
        }
        if (!hasAdminRole(roles)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Assistant is only available for ADMIN users");
        }
        if (!FINANCES_SCOPE.equalsIgnoreCase(appScope)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Assistant is only available for FINANCES");
        }
        ChatMessage last = request.messages().get(request.messages().size() - 1);
        if (!"user".equals(last.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The last message must be from the user");
        }
        if (!chatService.configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Assistant is not configured (GROQ_API_KEY missing)");
        }
        if (!quota.tryAcquire(userId)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Daily assistant quota reached");
        }

        SseEmitter emitter = new SseEmitter(ChatService.emitterTimeoutMs());
        chatService.stream(userId, request, emitter);
        return emitter;
    }

    private boolean hasAdminRole(String roles) {
        if (roles == null || roles.isBlank()) {
            return false;
        }
        return Arrays.stream(roles.split(","))
                .map(String::trim)
                .anyMatch(ADMIN_ROLE::equals);
    }
}
