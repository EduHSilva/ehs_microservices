package com.edu.silva.shops.domain.dtos.response;

import com.edu.silva.shops.domain.enums.FinanceSyncStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PurchaseListDTO(
        UUID id,
        String title,
        LocalDate date,
        String store,
        String notes,
        Instant createdAt,
        Instant updatedAt,
        long itemCount,
        BigDecimal total,
        FinanceSyncStatus financeSyncStatus,
        UUID financeTransactionId,
        String financeSyncError,
        Instant financeSyncedAt,
        String financeAccountId
) {
}
