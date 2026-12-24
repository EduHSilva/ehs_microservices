package com.edu.silva.payments.domain.dtos;

import java.util.Map;
import java.util.UUID;

public record SubscriptionMeResponse(
        UUID userId,
        boolean admin,
        SubscriptionSummaryResponse subscription,
        Map<String, AppEntitlement> apps
) {
}
