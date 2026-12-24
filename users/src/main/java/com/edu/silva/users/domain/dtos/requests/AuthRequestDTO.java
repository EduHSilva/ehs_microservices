package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;

public record AuthRequestDTO(
        @Email String email,
        @Schema(description = "User password (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password,
        @Schema(description = "Google ID token used for social login (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String tokenGmail,
        @NotNull(message = "app is required") AppScope app,
        UserRole role) {
}
