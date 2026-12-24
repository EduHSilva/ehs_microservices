package com.edu.silva.payments.domain.dtos;

import java.util.List;

public record AdminSubscriptionListResponse(
        long total,
        int page,
        int size,
        List<AdminSubscriptionResponse> items
) {
}
