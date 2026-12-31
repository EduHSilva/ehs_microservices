package com.edu.silva.shops.domain.dtos.response;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductWithLastPriceDTO(
        UUID productId,
        String productName,
        String unit,
        String category,
        BigDecimal lastPrice
) {
}
