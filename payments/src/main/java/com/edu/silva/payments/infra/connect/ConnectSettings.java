package com.edu.silva.payments.infra.connect;

import java.math.BigDecimal;

public class ConnectSettings {

    private final String country;
    private final String refreshUrl;
    private final String returnUrl;
    private final BigDecimal feePercent;
    private final long feeFixedCents;

    public ConnectSettings(
            String country,
            String siteBaseUrl,
            String refreshUrl,
            String returnUrl,
            BigDecimal feePercent,
            long feeFixedCents
    ) {
        String normalizedCountry = country == null ? "" : country.trim().toUpperCase();
        this.country = normalizedCountry.length() == 2 ? normalizedCountry : "BR";
        String base = normalizeBaseUrl(siteBaseUrl, "http://localhost");
        String defaultSettingsUrl = base + "/app/budgets/settings/payments";
        this.refreshUrl = trimToNull(refreshUrl) == null
                ? defaultSettingsUrl + "?connect=refresh"
                : trimToNull(refreshUrl);
        this.returnUrl = trimToNull(returnUrl) == null
                ? defaultSettingsUrl + "?connect=return"
                : trimToNull(returnUrl);
        BigDecimal percent = feePercent == null ? BigDecimal.ZERO : feePercent;
        if (percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(100)) >= 0) {
            throw new IllegalArgumentException("payments.connect.fee-percent deve estar entre 0 e 99.99");
        }
        if (feeFixedCents < 0) {
            throw new IllegalArgumentException("payments.connect.fee-fixed-cents não pode ser negativo");
        }
        this.feePercent = percent;
        this.feeFixedCents = feeFixedCents;
    }

    public String country() {
        return country;
    }

    public String refreshUrl() {
        return refreshUrl;
    }

    public String returnUrl() {
        return returnUrl;
    }

    public BigDecimal feePercent() {
        return feePercent;
    }

    public long feeFixedCents() {
        return feeFixedCents;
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
