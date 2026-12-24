package com.edu.silva.payments.domain.dtos;

import java.time.Instant;

public record SubscriptionSummaryResponse(
        String planCode,
        String planName,
        String cycle,
        String status,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        Instant graceUntil,
        boolean cancelAtPeriodEnd,
        Instant trialEnd
) {
}
