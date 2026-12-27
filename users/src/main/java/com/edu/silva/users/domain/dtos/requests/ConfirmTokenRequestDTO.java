package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;

public record ConfirmTokenRequestDTO(
        @NotBlank(message = "Informe o token")
        @Schema(description = "Token enviado por e-mail (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String token) {
}
