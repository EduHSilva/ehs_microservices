package com.silva.edu.finances.domain.dtos.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InternalExpenseTransactionRequest(
        @NotBlank @Size(max = 80) String accountId,
        @NotNull UUID categoryId,
        @NotNull @DecimalMin(value = "0.01") @Digits(integer = 15, fraction = 4) BigDecimal value,
        @NotBlank @Size(max = 255) String title,
        @NotNull LocalDate executionDate,
        @NotBlank @Size(max = 64) String importKey,
        @Size(max = 40) String importSource
) {
}
