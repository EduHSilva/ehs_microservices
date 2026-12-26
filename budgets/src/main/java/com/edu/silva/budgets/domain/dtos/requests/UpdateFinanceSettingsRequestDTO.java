package com.edu.silva.budgets.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

@Schema(description = "Configuração de sincronização de pagamentos recebidos com o Finanças.")
public record UpdateFinanceSettingsRequestDTO(
        @NotNull
        @Schema(description = "Liga ou desliga a sincronização automática de receitas no Finanças.", example = "true")
        Boolean syncEnabled,
        @Size(max = 80)
        @Schema(description = "ID da conta PJ do Finanças. Obrigatória quando syncEnabled=true.", example = "acc_pj_123")
        String accountId,
        @Schema(description = "ID da categoria de entrada do Finanças. Obrigatória quando syncEnabled=true.", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
        UUID categoryId
) {
}
