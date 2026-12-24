package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequestDTO(
        @NotBlank @Schema(description = "Current password (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String currentPassword,
        @NotBlank @Size(min = 8, message = "A nova senha deve ter ao menos 8 caracteres")
        @Schema(description = "New password (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String newPassword) {
}
