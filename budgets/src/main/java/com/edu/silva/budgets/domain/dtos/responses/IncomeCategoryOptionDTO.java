package com.edu.silva.budgets.domain.dtos.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Categoria de entrada do Finanças disponível para seleção.")
public record IncomeCategoryOptionDTO(
        @Schema(description = "ID da categoria no Finanças.")
        UUID id,
        @Schema(description = "Título da categoria.")
        String title,
        @Schema(description = "Cor da categoria.")
        String color,
        @Schema(description = "Chave padrão da categoria, quando existir.")
        String defaultKey
) {
}
