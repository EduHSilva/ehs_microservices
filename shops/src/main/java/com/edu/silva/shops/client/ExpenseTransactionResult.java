package com.edu.silva.shops.client;

import java.util.UUID;

public record ExpenseTransactionResult(
        UUID transactionId,
        boolean created
) {
}
