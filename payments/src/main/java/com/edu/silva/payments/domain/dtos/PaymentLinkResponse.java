package com.edu.silva.payments.domain.dtos;

import com.edu.silva.payments.domain.entities.PaymentLink;

import java.time.Instant;
import java.util.UUID;

public record PaymentLinkResponse(
        UUID id,
        UUID budgetId,
        String stripePaymentLinkId,
        String url,
        Long amountCents,
        String currency,
        String status,
        Instant paidAt,
        Instant createdAt
) {
    public static PaymentLinkResponse from(PaymentLink link) {
        return new PaymentLinkResponse(
                link.getId(),
                link.getBudgetId(),
                link.getStripePaymentLinkId(),
                link.getUrl(),
                link.getAmountCents(),
                link.getCurrency(),
                link.getStatus().name(),
                link.getPaidAt(),
                link.getCreatedDate()
        );
    }
}
