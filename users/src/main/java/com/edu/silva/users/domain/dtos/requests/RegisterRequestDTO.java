package com.edu.silva.users.domain.dtos.requests;

import io.swagger.v3.oas.annotations.media.Schema;

import com.edu.silva.users.domain.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

@Schema(description = "Dados para autocadastro. CPF é obrigatório e único; a role ADMIN não é permitida no cadastro.")
public record RegisterRequestDTO(
        @NotBlank(message = "Informe o e-mail")
        @Email(message = "Informe um e-mail válido")
        @Schema(description = "E-mail do usuário", example = "user@example.com")
        String email,
        @NotBlank(message = "Informe o nome de usuário")
        @Schema(description = "Nome de usuário", example = "user")
        String username,
        @NotBlank(message = "Informe a senha")
        @Schema(description = "Senha do usuário (write-only)", example = "SenhaSegura123", accessMode = Schema.AccessMode.WRITE_ONLY)
        String password,
        @NotBlank(message = "Informe o CPF")
        @Schema(
                description = "CPF obrigatório com 11 dígitos válidos; aceita máscara 000.000.000-00 e é normalizado para apenas dígitos.",
                example = "52998224725",
                pattern = "^\\d{11}$|^\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}$"
        )
        String cpf,
        @NotNull(message = "Informe a role")
        @Schema(
                description = "Role solicitada. ADMIN é proibido no autocadastro e retorna 400.",
                example = "BUDGETS"
        )
        UserRole role,
        @Schema(
                description = "Empresa já existente (opcional). Omita ou envie null; string vazia é inválida. Se omitido, cria uma empresa padrão.",
                example = "3fa85f64-5717-4562-b3fc-2c963f66afa6"
        )
        UUID companyID,
        @Schema(
                description = "Google ID token opcional para vincular a conta Google já no cadastro (write-only). "
                        + "Exige e-mail do Google verificado e igual ao e-mail informado.",
                accessMode = Schema.AccessMode.WRITE_ONLY
        )
        String tokenGmail
) {
    public RegisterRequestDTO(String email, String username, String password, String cpf,
                              UserRole role, UUID companyID) {
        this(email, username, password, cpf, role, companyID, null);
    }
}
