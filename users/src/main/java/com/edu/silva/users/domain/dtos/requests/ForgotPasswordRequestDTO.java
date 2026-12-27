package com.edu.silva.users.domain.dtos.requests;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ForgotPasswordRequestDTO(
        @NotBlank(message = "Informe o e-mail")
        @Email(message = "Informe um e-mail válido")
        String email) {
}
