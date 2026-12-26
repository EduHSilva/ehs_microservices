package com.silva.edu.finances.domain.dtos.response;

import java.util.UUID;

public record InternalIncomeTransactionResponse(
        UUID transactionId,
        boolean created
) {
}
