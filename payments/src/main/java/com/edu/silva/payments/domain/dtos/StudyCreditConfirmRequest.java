package com.edu.silva.payments.domain.dtos;

import java.util.UUID;

public record StudyCreditConfirmRequest(
        UUID purchaseId,
        UUID userId,
        Long amountCents,
        String currency,
        String paidAt
) {
}
