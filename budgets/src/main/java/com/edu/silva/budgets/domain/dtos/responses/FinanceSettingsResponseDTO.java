package com.edu.silva.budgets.domain.dtos.responses;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Configuração atual da integração Orçamentos → Finanças.")
public record FinanceSettingsResponseDTO(
        @Schema(description = "Sincronização automática habilitada.")
        boolean syncEnabled,
        @Schema(description = "ID da conta PJ usada para lançar receitas.")
        String accountId,
        @Schema(description = "ID da categoria de entrada usada nos lançamentos.")
        UUID categoryId,
        @Schema(description = "Indica se o plano pago de Orçamentos com integração está ativo para o usuário.")
        boolean planActive
) {
}
