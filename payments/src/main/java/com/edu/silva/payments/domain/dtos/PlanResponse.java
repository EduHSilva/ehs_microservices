package com.edu.silva.payments.domain.dtos;

import java.util.List;
import java.util.Map;

public record PlanResponse(
        String code,
        String name,
        String description,
        Integer trialDays,
        List<String> entitledApps,
        Map<String, PlanPriceResponse> prices
) {
}
