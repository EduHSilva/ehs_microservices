package com.edu.silva.shops.domain.dtos.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreatePendingItemRequest(
        @NotBlank(message = "Informe o nome do produto")
        @Size(max = 255, message = "O nome do produto deve ter no máximo 255 caracteres")
        String name,

        @Size(max = 20, message = "A unidade deve ter no máximo 20 caracteres")
        String unit,

        @Size(max = 60, message = "A categoria deve ter no máximo 60 caracteres")
        String category,

        @NotNull(message = "Informe a quantidade")
        @DecimalMin(value = "0.001", message = "A quantidade deve ser maior que zero")
        @Digits(integer = 9, fraction = 3, message = "A quantidade deve ter no máximo 3 casas decimais")
        BigDecimal quantity
) {
}
