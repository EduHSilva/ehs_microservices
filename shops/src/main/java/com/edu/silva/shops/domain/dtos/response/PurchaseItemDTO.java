package com.edu.silva.shops.domain.dtos.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PurchaseItemDTO(
        UUID id,
        UUID listId,
        UUID productId,
        BigDecimal quantity,
        BigDecimal unitPrice,
        LocalDate purchasedAt,
        String productName,
        String productUnit,
        String productCategory,
        BigDecimal subtotal
) {
}
