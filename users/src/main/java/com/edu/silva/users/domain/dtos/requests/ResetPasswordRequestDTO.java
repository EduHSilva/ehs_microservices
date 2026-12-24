package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequestDTO(
        @NotBlank @Schema(description = "Password reset token sent by email (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String token,
        @NotBlank @Size(min = 8, message = "A senha deve ter ao menos 8 caracteres")
        @Schema(description = "New password (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String newPassword) {
}
