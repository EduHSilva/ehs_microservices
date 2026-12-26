package com.edu.silva.payments.domain.dtos;

import com.edu.silva.payments.domain.entities.ConnectedAccount;
import com.edu.silva.payments.infra.connect.ConnectSettings;

import java.math.BigDecimal;
import java.util.List;

public record ConnectAccountResponse(
        boolean accountExists,
        boolean ready,
        boolean chargesEnabled,
        boolean payoutsEnabled,
        boolean detailsSubmitted,
        List<String> requirementsDue,
        String disabledReason,
        String country,
        BigDecimal cardFeePercent,
        long cardFeeFixedCents
) {
    public static ConnectAccountResponse empty(ConnectSettings settings) {
        return new ConnectAccountResponse(
                false, false, false, false, false, List.of(), null, null,
                settings.feePercent(), settings.feeFixedCents());
    }

    public static ConnectAccountResponse from(ConnectedAccount account, ConnectSettings settings) {
        return new ConnectAccountResponse(
                true,
                account.ready(),
                account.isChargesEnabled(),
                account.isPayoutsEnabled(),
                account.isDetailsSubmitted(),
                account.requirements(),
                account.getDisabledReason(),
                account.getCountry(),
                settings.feePercent(),
                settings.feeFixedCents()
        );
    }
}
