package com.edu.silva.users.domain.dtos.responses;


import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.entities.User;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Date;
import java.util.List;
import java.util.UUID;

public record LoginResponseDTO(
        UUID id,
        String username,
        String email,
        Date lastLogin,
        @Schema(description = "JWT session token (read-only)", accessMode = Schema.AccessMode.READ_ONLY)
        String token,
        List<String> roles,
        List<String> apps,
        String cpf,
        boolean googleLinked,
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
