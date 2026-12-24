package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;

public record ConfirmTokenRequestDTO(
        @NotBlank @Schema(description = "Token sent by email (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String token) {
}
