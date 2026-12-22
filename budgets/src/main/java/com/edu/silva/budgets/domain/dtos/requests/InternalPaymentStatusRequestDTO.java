package com.edu.silva.budgets.domain.dtos.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record InternalPaymentStatusRequestDTO(
        @NotNull UUID budgetId,
        @Size(max = 255) String paymentLinkId,
        @NotBlank String paymentStatus,
        Instant paidAt
) {
}
