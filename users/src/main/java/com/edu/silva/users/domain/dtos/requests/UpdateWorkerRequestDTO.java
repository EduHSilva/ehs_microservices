package com.edu.silva.users.domain.dtos.requests;

import com.edu.silva.users.domain.enums.WorkerType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateWorkerRequestDTO(
        @NotBlank String name,
        @NotBlank @Email String email,
        @NotBlank String phone,
        @NotBlank String cpf,
        @NotNull WorkerType type
) {
}
