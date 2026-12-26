package com.edu.silva.budgets.client;

public record PaymentLinkResult(
        String id,
        String stripePaymentLinkId,
        String url,
        Long amountCents,
        Long baseAmountCents,
        Long feeAmountCents,
        String status
) {
    public PaymentLinkResult(
            String id,
            String stripePaymentLinkId,
            String url,
            Long amountCents,
            String status
    ) {
        this(id, stripePaymentLinkId, url, amountCents, amountCents, 0L, status);
    }
}
