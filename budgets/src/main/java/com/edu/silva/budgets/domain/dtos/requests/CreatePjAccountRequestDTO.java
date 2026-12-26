package com.edu.silva.budgets.domain.dtos.requests;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreatePjAccountRequestDTO(
        @NotBlank @Size(max = 120) String name
) {
}
