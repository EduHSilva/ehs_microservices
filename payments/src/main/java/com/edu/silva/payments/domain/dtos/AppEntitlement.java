package com.edu.silva.payments.domain.dtos;

import java.util.Map;

/**
 * Entitlement de um app. {@code plan} é {@code PAY} ou {@code FREE}; {@code limits}
 * com valor {@code null} significa ilimitado.
 */
public record AppEntitlement(
        String plan,
        Map<String, Boolean> features,
        Map<String, Integer> limits
) {
    public static final String PLAN_PAY = "PAY";
    public static final String PLAN_FREE = "FREE";
}
