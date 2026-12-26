package com.edu.silva.budgets.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Dados para criar uma conta PJ no Finanças a partir do Orçamentos.")
public record CreatePjAccountRequestDTO(
        @NotBlank
        @Size(max = 120)
        @Schema(description = "Nome da nova conta PJ.", example = "Conta PJ Serviços")
        String name
) {
}
