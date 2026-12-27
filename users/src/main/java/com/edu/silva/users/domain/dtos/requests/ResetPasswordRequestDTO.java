package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequestDTO(
        @NotBlank(message = "Informe o token")
        @Schema(description = "Token de redefinição de senha enviado por e-mail (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String token,
        @NotBlank(message = "Informe a nova senha") @Size(min = 8, message = "A senha deve ter ao menos 8 caracteres")
        @Schema(description = "Nova senha (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String newPassword) {
}
