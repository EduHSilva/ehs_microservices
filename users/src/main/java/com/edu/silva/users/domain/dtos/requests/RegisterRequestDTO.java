package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import com.edu.silva.users.domain.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;
public record RegisterRequestDTO(
        @NotBlank @Email String email,
        @NotBlank String username,
        @NotBlank @Schema(description = "User password (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password,
        @NotBlank String cpf,
        @NotNull UserRole role,
        UUID companyID,
        @Schema(description = "Optional Google ID token to link the account on signup (write-only)", accessMode = Schema.AccessMode.WRITE_ONLY)
        String tokenGmail
) {
    public RegisterRequestDTO(String email, String username, String password, String cpf,
                              UserRole role, UUID companyID) {
        this(email, username, password, cpf, role, companyID, null);
    }
}
