package com.edu.silva.shops.domain.dtos.response;

import java.util.UUID;

public record ExpenseCategoryOptionDTO(
        UUID id,
        String title,
        String color,
        String defaultKey
) {
}
