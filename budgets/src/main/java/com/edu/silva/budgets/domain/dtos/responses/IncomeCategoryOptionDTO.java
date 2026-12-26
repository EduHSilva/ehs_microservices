package com.edu.silva.budgets.domain.dtos.responses;

import java.util.UUID;

public record IncomeCategoryOptionDTO(
        UUID id,
        String title,
        String color,
        String defaultKey
) {
}
