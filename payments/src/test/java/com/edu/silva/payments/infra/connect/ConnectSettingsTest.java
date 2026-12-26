package com.edu.silva.payments.infra.connect;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectSettingsTest {

    @Test
    void shouldUseDefaultsAndDeriveSettingsUrlsFromSiteBase() {
        ConnectSettings settings = new ConnectSettings(
                null, "https://app.example.com/", null, "  ", new BigDecimal("3.99"), 39L);

        assertThat(settings.country()).isEqualTo("BR");
        assertThat(settings.refreshUrl())
                .isEqualTo("https://app.example.com/app/budgets/settings/payments?connect=refresh");
        assertThat(settings.returnUrl())
                .isEqualTo("https://app.example.com/app/budgets/settings/payments?connect=return");
        assertThat(settings.feePercent()).isEqualByComparingTo("3.99");
        assertThat(settings.feeFixedCents()).isEqualTo(39L);
    }

    @Test
    void shouldNormalizeExplicitCountryAndUrls() {
        ConnectSettings settings = new ConnectSettings(
                " us ", "http://localhost", " https://app/refresh ", "https://app/return",
                null, 0L);

        assertThat(settings.country()).isEqualTo("US");
        assertThat(settings.refreshUrl()).isEqualTo("https://app/refresh");
        assertThat(settings.returnUrl()).isEqualTo("https://app/return");
        assertThat(settings.feePercent()).isEqualByComparingTo("0");
    }

    @Test
    void shouldFallbackCountryWhenInvalid() {
        assertThat(new ConnectSettings("USA", null, null, null, BigDecimal.ZERO, 0L).country())
                .isEqualTo("BR");
    }

    @Test
    void shouldAcceptLowercaseTwoLetterCountry() {
        assertThat(new ConnectSettings("br", null, null, null, BigDecimal.ZERO, 0L).country())
                .isEqualTo("BR");
    }

    @Test
    void shouldFallbackSiteBaseToLocalhost() {
        ConnectSettings settings = new ConnectSettings("BR", null, null, null, BigDecimal.ZERO, 0L);

        assertThat(settings.refreshUrl())
                .isEqualTo("http://localhost/app/budgets/settings/payments?connect=refresh");
        assertThat(settings.returnUrl())
                .isEqualTo("http://localhost/app/budgets/settings/payments?connect=return");
    }

    @Test
    void shouldRejectInvalidFeePercentAndNegativeFixedCents() {
        assertThatThrownBy(() -> new ConnectSettings(
                "BR", null, null, null, new BigDecimal("-0.01"), 0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConnectSettings(
                "BR", null, null, null, new BigDecimal("100"), 0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConnectSettings(
                "BR", null, null, null, BigDecimal.ZERO, -1L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
