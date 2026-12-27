package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequestDTO(
        @NotBlank(message = "Informe a senha atual")
        @Schema(description = "Senha atual (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String currentPassword,
        @NotBlank(message = "Informe a nova senha") @Size(min = 8, message = "A nova senha deve ter ao menos 8 caracteres")
        @Schema(description = "Nova senha (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String newPassword) {
}
