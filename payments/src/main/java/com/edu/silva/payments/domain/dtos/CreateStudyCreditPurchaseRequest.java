package com.edu.silva.payments.domain.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateStudyCreditPurchaseRequest(
        @NotNull UUID userId,
        @Size(max = 2048) String returnUrl
) {
}
