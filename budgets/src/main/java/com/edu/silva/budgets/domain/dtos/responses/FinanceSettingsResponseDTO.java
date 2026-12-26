package com.edu.silva.budgets.domain.dtos.responses;

import java.util.UUID;

public record FinanceSettingsResponseDTO(
        boolean syncEnabled,
        String accountId,
        UUID categoryId,
        boolean planActive
) {
}
