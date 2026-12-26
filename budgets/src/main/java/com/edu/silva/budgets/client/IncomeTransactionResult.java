package com.edu.silva.budgets.client;

import java.util.UUID;

public record IncomeTransactionResult(
        UUID transactionId,
        boolean created
) {
}
