package com.edu.silva.shops.domain.dtos.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record UpdatePurchaseListRequest(
        @NotBlank(message = "Informe o título da compra")
        @Size(max = 255, message = "O título deve ter no máximo 255 caracteres")
        String title,

        @NotNull(message = "Informe a data da compra")
        LocalDate date,

        @Size(max = 255, message = "O estabelecimento deve ter no máximo 255 caracteres")
        String store,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres")
        String notes
) {
}
