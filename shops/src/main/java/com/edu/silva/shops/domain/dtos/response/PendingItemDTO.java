package com.edu.silva.shops.domain.dtos.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PendingItemDTO(
        UUID id,
        UUID productId,
        BigDecimal quantity,
        Instant createdAt,
        String productName,
        String productUnit,
        String productCategory
) {
}
