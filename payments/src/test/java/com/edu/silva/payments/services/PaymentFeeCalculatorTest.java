package com.edu.silva.payments.services;

import com.edu.silva.payments.infra.connect.ConnectSettings;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentFeeCalculatorTest {

    private PaymentFeeCalculator calculator(String percent, long fixedCents) {
        return new PaymentFeeCalculator(new ConnectSettings(
                "BR", "http://localhost", null, null, new BigDecimal(percent), fixedCents));
    }

    @Test
    void shouldReturnFullAmountWithoutFeeWhenRatesAreZero() {
        PaymentFeeCalculator.PaymentFeeQuote quote = calculator("0", 0L).quote(12345L);

        assertThat(quote.baseAmountCents()).isEqualTo(12345L);
        assertThat(quote.feeAmountCents()).isZero();
        assertThat(quote.totalAmountCents()).isEqualTo(12345L);
    }

    @Test
    void shouldGrossUpCardFeeWithDefaultPercentAndFixedCents() {
        PaymentFeeCalculator.PaymentFeeQuote quote = calculator("3.99", 39L).quote(12345L);

        assertThat(quote.baseAmountCents()).isEqualTo(12345L);
        assertThat(quote.feeAmountCents()).isEqualTo(554L);
        assertThat(quote.totalAmountCents()).isEqualTo(12899L);
        assertThat(quote.totalAmountCents()).isEqualTo(quote.baseAmountCents() + quote.feeAmountCents());
    }

    @Test
    void shouldRoundTotalUpToNextCent() {
        PaymentFeeCalculator.PaymentFeeQuote quote = calculator("3.99", 39L).quote(10000L);

        assertThat(quote.totalAmountCents()).isEqualTo(10457L);
        assertThat(quote.feeAmountCents()).isEqualTo(457L);
    }

    @Test
    void shouldSupportPercentOnlyConfiguration() {
        PaymentFeeCalculator.PaymentFeeQuote quote = calculator("10", 0L).quote(100L);

        assertThat(quote.totalAmountCents()).isEqualTo(112L);
        assertThat(quote.feeAmountCents()).isEqualTo(12L);
    }

    @Test
    void shouldExposeConfiguredRates() {
        PaymentFeeCalculator calculator = calculator("3.99", 39L);

        assertThat(calculator.percent()).isEqualByComparingTo("3.99");
        assertThat(calculator.fixedCents()).isEqualTo(39L);
    }

    @Test
    void shouldRejectNonPositiveBaseAmount() {
        PaymentFeeCalculator calculator = calculator("3.99", 39L);

        assertThatThrownBy(() -> calculator.quote(0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> calculator.quote(-1L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
