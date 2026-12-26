package com.edu.silva.budgets.client;

import java.util.UUID;

public record IncomeCategoryResult(
        UUID id,
        String title,
        String color,
        String defaultKey
) {
}
