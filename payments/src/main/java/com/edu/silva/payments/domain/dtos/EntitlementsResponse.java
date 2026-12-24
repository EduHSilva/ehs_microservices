package com.edu.silva.payments.domain.dtos;

import java.util.Map;
import java.util.UUID;

public record EntitlementsResponse(
        UUID userId,
        Map<String, AppEntitlement> apps
) {
}
