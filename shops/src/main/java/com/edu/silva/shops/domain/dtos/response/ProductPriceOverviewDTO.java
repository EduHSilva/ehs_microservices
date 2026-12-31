package com.edu.silva.shops.domain.dtos.response;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductPriceOverviewDTO(
        UUID productId,
        String productName,
        String unit,
        String category,
        int purchaseCount,
        BigDecimal lastPrice,
        BigDecimal previousPrice,
        BigDecimal minPrice,
        BigDecimal maxPrice,
        BigDecimal avgPrice
) {
}
