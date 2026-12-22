package com.edu.silva.budgets.client;

import java.util.UUID;

public record CreatePaymentLinkCommand(
        UUID budgetId,
        UUID userId,
        UUID approvalToken,
        String clientName,
        String clientEmail,
        Long amountCents,
        String currency,
        String description,
        String returnUrl
) {
}
