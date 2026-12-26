package com.edu.silva.payments.domain.dtos;

import com.edu.silva.payments.domain.entities.StudyCreditPurchase;

import java.time.Instant;
import java.util.UUID;

public record StudyCreditPurchaseResponse(
        UUID id,
        UUID userId,
        String stripePaymentLinkId,
        String url,
        Long amountCents,
        String currency,
        String status,
        Instant paidAt,
        Instant createdAt
) {
    public static StudyCreditPurchaseResponse from(StudyCreditPurchase purchase) {
        return new StudyCreditPurchaseResponse(
                purchase.getId(),
                purchase.getUserId(),
                purchase.getStripePaymentLinkId(),
                purchase.getUrl(),
                purchase.getAmountCents(),
                purchase.getCurrency(),
                purchase.getStatus().name(),
                purchase.getPaidAt(),
                purchase.getCreatedDate()
        );
    }
}
