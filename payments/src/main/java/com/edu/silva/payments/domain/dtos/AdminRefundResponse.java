package com.edu.silva.payments.domain.dtos;

public record AdminRefundResponse(
        String refundId,
        String chargeId,
        String paymentIntentId,
        Long amountCents,
        String currency,
        String status
) {
}
