package com.edu.silva.shops.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record UpsertExpenseCommand(
        String accountId,
        UUID categoryId,
        BigDecimal value,
        String title,
        LocalDate executionDate,
        String importKey,
        String importSource
) {
}
