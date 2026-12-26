package com.silva.edu.finances.domain.dtos.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record InternalCreatePjAccountRequest(
        @NotBlank @Size(max = 120) String name
) {
}
