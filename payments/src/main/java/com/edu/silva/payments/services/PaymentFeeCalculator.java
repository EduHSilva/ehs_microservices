package com.edu.silva.payments.services;

import com.edu.silva.payments.infra.connect.ConnectSettings;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class PaymentFeeCalculator {

    private final BigDecimal percent;
    private final long fixedCents;

    public PaymentFeeCalculator(ConnectSettings settings) {
        this.percent = settings.feePercent();
        this.fixedCents = settings.feeFixedCents();
    }

    public PaymentFeeQuote quote(long baseAmountCents) {
        if (baseAmountCents <= 0) {
            throw new IllegalArgumentException("baseAmountCents deve ser maior que zero");
        }
        if (percent.signum() == 0 && fixedCents == 0) {
            return new PaymentFeeQuote(baseAmountCents, 0L, baseAmountCents);
        }
        BigDecimal factor = BigDecimal.ONE.subtract(
                percent.divide(BigDecimal.valueOf(100), 8, RoundingMode.HALF_UP));
        BigDecimal numerator = BigDecimal.valueOf(baseAmountCents)
                .add(BigDecimal.valueOf(fixedCents));
        long total = numerator.divide(factor, 0, RoundingMode.CEILING).longValueExact();
        long fee = total - baseAmountCents;
        return new PaymentFeeQuote(baseAmountCents, fee, total);
    }

    public BigDecimal percent() {
        return percent;
    }

    public long fixedCents() {
        return fixedCents;
    }

    public record PaymentFeeQuote(long baseAmountCents, long feeAmountCents, long totalAmountCents) {
    }
}
