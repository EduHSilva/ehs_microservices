package com.edu.silva.budgets.domain.dtos.responses;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Conta PJ do Finanças disponível para seleção.")
public record FinanceAccountOptionDTO(
        @Schema(description = "ID da conta no Finanças.")
        String id,
        @Schema(description = "Nome da conta.")
        String name,
        @Schema(description = "Moeda da conta.", example = "BRL")
        String currency
) {
}
