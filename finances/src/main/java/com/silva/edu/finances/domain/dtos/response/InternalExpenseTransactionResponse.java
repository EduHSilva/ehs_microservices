package com.silva.edu.finances.domain.dtos.response;

import java.util.UUID;

public record InternalExpenseTransactionResponse(
        UUID transactionId,
        boolean created
) {
}
