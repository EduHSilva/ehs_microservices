package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record GoogleLinkRequestDTO(
        @NotBlank(message = "Informe o token do Google")
        @Schema(description = "Google ID token usado para vincular a conta (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String tokenGmail
) {
}
