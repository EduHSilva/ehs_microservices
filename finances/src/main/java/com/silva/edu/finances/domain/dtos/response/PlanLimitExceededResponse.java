package com.silva.edu.finances.domain.dtos.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Corpo do erro HTTP 402 quando uma acao excede o plano atual (FREE/PAY) do
 * usuario. {@code limit}/{@code current} sao numericos nos limites de uso
 * (ex.: {@code accountsPf}); em features booleanas ({@code memberInvites},
 * {@code transfers}, {@code statementImport}) usam {@code limit=0} e
 * {@code current=null}.
 */
@Schema(description = "Bloqueio de recurso ou limite do plano (HTTP 402)")
public record PlanLimitExceededResponse(
        @Schema(example = "PLAN_LIMIT_EXCEEDED") String code,
        @Schema(example = "accountsPf") String feature,
        @Schema(example = "1") Integer limit,
        @Schema(example = "1") Long current,
        String message
) {
    public static final String CODE = "PLAN_LIMIT_EXCEEDED";
}
