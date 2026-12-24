package com.edu.silva.payments.infra.config;

import com.edu.silva.payments.domain.enums.PlanCode;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;

import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Configuração de assinaturas resolvida no boot. Preços/IDs do Stripe vêm do
 * ambiente ({@code STRIPE_PRICE_*}); URLs de retorno têm padrões derivados de
 * {@code SERVER_URL} (sites em {@code /app/finances/}, {@code /app/budgets/} e
 * {@code /app/} para o plano "Tudo").
 */
public class SubscriptionSettings {

    private final int graceDays;
    private final int trialDays;
    private final String siteBaseUrl;
    private final String checkoutSuccessUrl;
    private final String checkoutCancelUrl;
    private final String portalReturnUrl;
    private final Map<PlanCode, Map<SubscriptionCycle, String>> stripePriceIds;

    public SubscriptionSettings(
            int graceDays,
            int trialDays,
            String siteBaseUrl,
            String checkoutSuccessUrl,
            String checkoutCancelUrl,
            String portalReturnUrl,
            Map<PlanCode, Map<SubscriptionCycle, String>> stripePriceIds
    ) {
        this.graceDays = Math.max(0, graceDays);
        this.trialDays = Math.max(0, trialDays);
        this.siteBaseUrl = normalizeBaseUrl(siteBaseUrl, "http://localhost");
        this.checkoutSuccessUrl = trimToNull(checkoutSuccessUrl);
        this.checkoutCancelUrl = trimToNull(checkoutCancelUrl);
        this.portalReturnUrl = trimToNull(portalReturnUrl);
        Map<PlanCode, Map<SubscriptionCycle, String>> copy = new EnumMap<>(PlanCode.class);
        if (stripePriceIds != null) {
            stripePriceIds.forEach((plan, cycles) -> {
                Map<SubscriptionCycle, String> cycleCopy = new EnumMap<>(SubscriptionCycle.class);
                if (cycles != null) {
                    cycleCopy.putAll(cycles);
                }
                copy.put(plan, Collections.unmodifiableMap(cycleCopy));
            });
        }
        this.stripePriceIds = Collections.unmodifiableMap(copy);
    }

    public int graceDays() {
        return graceDays;
    }

    public int trialDays() {
        return trialDays;
    }

    public String siteBaseUrl() {
        return siteBaseUrl;
    }

    public String priceId(PlanCode plan, SubscriptionCycle cycle) {
        Map<SubscriptionCycle, String> cycles = stripePriceIds.get(plan);
        if (cycles == null) {
            return null;
        }
        String value = cycles.get(cycle);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public String successUrl(PlanCode plan) {
        if (checkoutSuccessUrl != null) {
            return checkoutSuccessUrl;
        }
        return siteBaseUrl + planDefaultPath(plan) + "?checkout=success";
    }

    public String cancelUrl(PlanCode plan) {
        if (checkoutCancelUrl != null) {
            return checkoutCancelUrl;
        }
        return siteBaseUrl + planDefaultPath(plan) + "?checkout=cancel";
    }

    public String portalReturnUrl() {
        if (portalReturnUrl != null) {
            return portalReturnUrl;
        }
        return siteBaseUrl + "/app/";
    }

    public Instant graceDeadline(Instant now) {
        return now.plus(Duration.ofDays(graceDays));
    }

    /** Resolve o plano a partir do price id configurado (fallback p/ eventos sem metadata). */
    public PlanCode planForPriceId(String priceId) {
        if (priceId == null || priceId.isBlank()) {
            return null;
        }
        for (Map.Entry<PlanCode, Map<SubscriptionCycle, String>> entry : stripePriceIds.entrySet()) {
            for (String configured : entry.getValue().values()) {
                if (configured != null && configured.trim().equals(priceId.trim())) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    /** Resolve o ciclo a partir do price id configurado (fallback p/ eventos sem metadata). */
    public SubscriptionCycle cycleForPriceId(String priceId) {
        if (priceId == null || priceId.isBlank()) {
            return null;
        }
        for (Map<SubscriptionCycle, String> cycles : stripePriceIds.values()) {
            for (Map.Entry<SubscriptionCycle, String> entry : cycles.entrySet()) {
                if (entry.getValue() != null && entry.getValue().trim().equals(priceId.trim())) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }

    private String planDefaultPath(PlanCode plan) {
        return switch (plan) {
            case FINANCES -> "/app/finances/";
            case BUDGETS -> "/app/budgets/";
            case FITNESS -> "/app/fitness/";
            case ALL -> "/app/";
        };
    }

    private static String normalizeBaseUrl(String value, String fallback) {
        String trimmed = trimToNull(value);
        String base = trimmed == null ? fallback : trimmed;
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
