package com.edu.silva.assistant.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Uma rodada de conversa vinda do widget. O histórico é curto e vive só no
 * cliente; o servidor não persiste mensagens.
 */
public record ChatRequest(
        @NotEmpty @Size(max = 20) List<@Valid ChatMessage> messages,
        @NotBlank String accountId,
        String month,
        String locale) {
}
