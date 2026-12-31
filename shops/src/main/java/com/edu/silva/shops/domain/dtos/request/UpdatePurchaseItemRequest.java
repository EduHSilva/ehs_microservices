package com.edu.silva.shops.domain.dtos.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdatePurchaseItemRequest(
        @NotNull(message = "Informe a quantidade")
        @DecimalMin(value = "0.001", message = "A quantidade deve ser maior que zero")
        @Digits(integer = 9, fraction = 3, message = "A quantidade deve ter no máximo 3 casas decimais")
        BigDecimal quantity,

        @NotNull(message = "Informe o preço unitário")
        @DecimalMin(value = "0.00", message = "O preço unitário não pode ser negativo")
        @Digits(integer = 12, fraction = 2, message = "O preço unitário deve ter no máximo 2 casas decimais")
        BigDecimal unitPrice,

        @NotNull(message = "Informe a data da compra")
        LocalDate purchasedAt
) {
}
