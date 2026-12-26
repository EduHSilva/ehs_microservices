package com.edu.silva.budgets.domain.dtos.responses;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Bloqueio de recurso do plano de Orçamentos (HTTP 402).")
public record PlanLimitExceededResponse(
        @Schema(example = "PLAN_LIMIT_EXCEEDED") String code,
        @Schema(description = "Feature bloqueada, ex.: financesIntegration", example = "financesIntegration") String feature,
        @Schema(example = "0") Integer limit,
        @Schema(description = "Uso atual; null para features booleanas", example = "0") Long current,
        String message
) {
    public static final String CODE = "PLAN_LIMIT_EXCEEDED";
}
