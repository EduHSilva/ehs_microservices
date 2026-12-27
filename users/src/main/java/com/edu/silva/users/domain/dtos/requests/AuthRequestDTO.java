package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.enums.UserRole;
import jakarta.validation.constraints.NotNull;

@Schema(description = "Login por e-mail/CPF e senha ou por Google ID token.")
public record AuthRequestDTO(
        @Schema(
                description = "E-mail ou CPF para login local (obrigatório quando não usar tokenGmail). "
                        + "Aceita CPF com ou sem máscara.",
                example = "user@example.com"
        )
        String email,
        @Schema(description = "Senha para login local (write-only). Também confirma o vínculo do Google no login.", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password,
        @Schema(
                description = "Google ID token para login social (write-only). Autentica contas já vinculadas; "
                        + "com password também vincula o Google durante o login.",
                accessMode = Schema.AccessMode.WRITE_ONLY
        )
        String tokenGmail,
        @NotNull(message = "Informe a aplicação")
        @Schema(description = "Aplicação de destino do JWT.", example = "FINANCES")
        AppScope app,
        @Schema(description = "Role opcional solicitada no login.")
        UserRole role) {
}
