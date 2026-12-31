package com.edu.silva.shops.domain.dtos.response;

import java.util.UUID;

public record FinanceSettingsResponseDTO(
        boolean syncEnabled,
        String accountId,
        UUID categoryId
) {
}
