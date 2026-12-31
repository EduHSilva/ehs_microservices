package com.edu.silva.shops.domain.dtos.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PriceObservationDTO(
        UUID id,
        UUID productId,
        UUID listId,
        String listTitle,
        LocalDate purchasedAt,
        BigDecimal unitPrice,
        BigDecimal quantity
) {
}
