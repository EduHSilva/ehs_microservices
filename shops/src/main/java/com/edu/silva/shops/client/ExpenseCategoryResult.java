package com.edu.silva.shops.client;

import java.util.UUID;

public record ExpenseCategoryResult(
        UUID id,
        String title,
        String color,
        String defaultKey
) {
}
