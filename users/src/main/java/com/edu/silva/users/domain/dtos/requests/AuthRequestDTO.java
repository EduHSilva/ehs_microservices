package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Login por e-mail/senha ou por Google ID token de uma conta já vinculada.")
public record AuthRequestDTO(
        @Email
        @Schema(description = "E-mail para login local (obrigatório quando não usar tokenGmail).", example = "user@example.com")
        String email,
        @Schema(description = "Senha para login local (write-only).", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password,
        @Schema(
                description = "Google ID token para login social (write-only). Só autentica se a conta Google já estiver vinculada a um usuário.",
                accessMode = Schema.AccessMode.WRITE_ONLY
        )
        String tokenGmail,
        @NotNull(message = "app is required")
        @Schema(description = "Aplicação de destino do JWT.", example = "FINANCES")
        AppScope app,
        @Schema(description = "Role opcional solicitada no login.")
        UserRole role) {
}
