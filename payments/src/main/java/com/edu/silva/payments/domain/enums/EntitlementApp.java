package com.edu.silva.payments.domain.enums;

/**
 * Aplicativos cobertos por assinaturas no {@code payments}. Estudos (STUDY) não é
 * coberto por assinatura (crédito avulso no próprio serviço) e não aparece nos
 * entitlements.
 */
public enum EntitlementApp {
    FINANCES,
    BUDGETS,
    FITNESS
}
