package com.edu.silva.payments.domain.dtos;

import java.time.Instant;
import java.util.UUID;

public record AdminSubscriptionResponse(
        UUID id,
        UUID userId,
        String username,
        String email,
        String planCode,
        String planName,
        String cycle,
        String status,
        String stripeStatus,
        String stripeCustomerId,
        String stripeSubscriptionId,
        Instant currentPeriodStart,
        Instant currentPeriodEnd,
        Instant graceUntil,
        boolean cancelAtPeriodEnd,
        Instant trialEnd,
        Instant createdAt,
        Instant updatedAt
) {
}
