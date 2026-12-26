package com.edu.silva.budgets.domain.dtos.responses;

public record PlanLimitExceededResponse(
        String code,
        String feature,
        Integer limit,
        Long current,
        String message
) {
    public static final String CODE = "PLAN_LIMIT_EXCEEDED";
}
