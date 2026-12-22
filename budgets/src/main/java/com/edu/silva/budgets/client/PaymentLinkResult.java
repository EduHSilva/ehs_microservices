package com.edu.silva.budgets.client;

public record PaymentLinkResult(
        String id,
        String stripePaymentLinkId,
        String url,
        Long amountCents,
        String status
) {
}
