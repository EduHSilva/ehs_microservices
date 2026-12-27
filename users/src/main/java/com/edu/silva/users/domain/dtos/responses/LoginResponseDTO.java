package com.edu.silva.users.domain.dtos.responses;


import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.entities.User;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Schema(description = "Resposta de autenticação com dados do usuário e token JWT.")
public record LoginResponseDTO(
        UUID id,
        String username,
        String email,
        Date lastLogin,
        @Schema(description = "Token JWT da sessão (somente leitura)", accessMode = Schema.AccessMode.READ_ONLY)
        String token,
        List<String> roles,
        List<String> apps,
        @Schema(description = "CPF do usuário (11 dígitos)", example = "52998224725")
        String cpf,
        @Schema(description = "Indica se existe uma conta Google vinculada a este usuário")
        boolean googleLinked,
        @Schema(description = "E-mail da conta Google vinculada, quando houver; não é usado para login por e-mail")
        String googleEmail) {

    /** Compatibilidade para chamadas existentes que não precisam dos campos de perfil. */
    public LoginResponseDTO(UUID id, String username, String email, Date lastLogin, String token,
                            List<String> roles, List<String> apps) {
        this(id, username, email, lastLogin, token, roles, apps, null, false, null);
    }

    public static LoginResponseDTO of(User user, String token) {
        List<String> roleNames = user.getRoles().stream()
                .map(Enum::name)
                .toList();
        boolean linked = user.getGoogleSub() != null && !user.getGoogleSub().isBlank();
        return new LoginResponseDTO(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getLastLogin(),
                token,
                roleNames,
                AppScope.appsFor(roleNames).stream().map(Enum::name).toList(),
                user.getCpf(),
                linked,
                linked ? user.getGoogleEmail() : null);
    }
}
