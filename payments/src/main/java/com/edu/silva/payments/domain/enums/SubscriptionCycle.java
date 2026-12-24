package com.edu.silva.payments.domain.enums;

import java.util.Locale;

public enum SubscriptionCycle {
    MONTHLY,
    QUARTERLY,
    YEARLY;

    public static SubscriptionCycle parse(String value) {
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
