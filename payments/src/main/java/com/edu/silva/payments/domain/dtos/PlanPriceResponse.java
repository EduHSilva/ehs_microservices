package com.edu.silva.payments.domain.dtos;

public record PlanPriceResponse(
        Long priceCents,
        String currency
) {
}
