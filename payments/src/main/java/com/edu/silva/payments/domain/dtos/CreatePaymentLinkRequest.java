package com.edu.silva.payments.domain.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreatePaymentLinkRequest(
        @NotNull UUID budgetId,
        @NotNull UUID userId,
        UUID approvalToken,
        @Size(max = 255) String clientName,
        @Email @Size(max = 255) String clientEmail,
        @NotNull @Min(1) Long amountCents,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @Size(max = 250) String description,
        @Size(max = 2048) String returnUrl
) {
}
