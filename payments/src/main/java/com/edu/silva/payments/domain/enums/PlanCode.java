package com.edu.silva.payments.domain.enums;

import java.util.Locale;

public enum PlanCode {
    FINANCES,
    BUDGETS,
    FITNESS,
    ALL;

    public static PlanCode parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
