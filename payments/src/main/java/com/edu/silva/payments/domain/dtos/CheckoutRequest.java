package com.edu.silva.payments.domain.dtos;

public record CheckoutRequest(
        String planCode,
        String cycle
) {
}
