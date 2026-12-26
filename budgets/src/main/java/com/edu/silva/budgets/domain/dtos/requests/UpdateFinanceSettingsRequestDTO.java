package com.edu.silva.budgets.domain.dtos.requests;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record UpdateFinanceSettingsRequestDTO(
        @NotNull Boolean syncEnabled,
        @Size(max = 80) String accountId,
        UUID categoryId
) {
}
