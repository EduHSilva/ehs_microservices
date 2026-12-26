package com.edu.silva.common.entitlements;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Entitlement de um app retornado pelo {@code payments}: plano ({@code FREE}/{@code PAY}),
 * features booleanas e limites inteiros. Em {@link #limits()} um valor {@code null}
 * significa <strong>ilimitado</strong>.
 *
 * <p>Os mapas são imutáveis, mas aceitam valores {@code null} em {@code limits}
 * (necessário para representar "ilimitado" no contrato do {@code payments}).</p>
 */
public final class AppEntitlement {

    public static final String PLAN_FREE = "FREE";
    public static final String PLAN_PAY = "PAY";

    private final String plan;
    private final Map<String, Boolean> features;
    private final Map<String, Integer> limits;

    public AppEntitlement(String plan, Map<String, Boolean> features, Map<String, Integer> limits) {
        this.plan = plan == null || plan.isBlank() ? PLAN_FREE : plan.trim().toUpperCase(java.util.Locale.ROOT);
        this.features = features == null ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(features));
        this.limits = limits == null ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(limits));
    }

    public String plan() {
        return plan;
    }

    public Map<String, Boolean> features() {
        return features;
    }

    public Map<String, Integer> limits() {
        return limits;
    }

    public boolean isPaid() {
        return PLAN_PAY.equals(plan);
    }

    public boolean isFree() {
        return !isPaid();
    }

    /** {@code true} somente quando a feature existe e está habilitada. */
    public boolean hasFeature(String feature) {
        return feature != null && Boolean.TRUE.equals(features.get(feature));
    }

    /**
     * Limite cadastrado para o recurso. Retorna {@code null} quando o limite é
     * ilimitado ou não foi informado.
     */
    public Integer limit(String limitName) {
        return limitName == null ? null : limits.get(limitName);
    }
}
