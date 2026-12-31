package com.edu.silva.shops.domain.dtos.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateFinanceSettingsRequest(
        @NotNull(message = "Informe se a integração está ativa")
        Boolean syncEnabled,

        @Size(max = 80, message = "A conta deve ter no máximo 80 caracteres")
        String accountId,

        UUID categoryId
) {
}
