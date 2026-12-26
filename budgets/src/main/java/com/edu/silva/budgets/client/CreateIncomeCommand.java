package com.edu.silva.budgets.client;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateIncomeCommand(
        String accountId,
        UUID categoryId,
        BigDecimal value,
        String title,
        LocalDate executionDate,
        String importKey
) {
}
