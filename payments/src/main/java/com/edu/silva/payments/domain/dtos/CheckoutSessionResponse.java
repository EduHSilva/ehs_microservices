package com.edu.silva.payments.domain.dtos;

public record CheckoutSessionResponse(
        String sessionId,
        String url
) {
}
