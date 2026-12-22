package com.edu.silva.payments.domain.dtos;

import java.util.UUID;

public record BudgetPaymentCallbackRequest(
        UUID budgetId,
        String paymentLinkId,
        String paymentStatus,
        String paidAt
) {
}
