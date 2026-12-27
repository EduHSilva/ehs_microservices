package com.edu.silva.users.domain.dtos.requests;

import com.edu.silva.users.domain.enums.WorkerType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateWorkerRequestDTO(
        @NotBlank(message = "Informe o nome") String name,
        @NotBlank(message = "Informe o e-mail") @Email(message = "Informe um e-mail válido") String email,
        @NotBlank(message = "Informe o telefone") String phone,
        @NotBlank(message = "Informe o CPF") String cpf,
        @NotNull(message = "Informe o tipo") WorkerType type
) {
}
