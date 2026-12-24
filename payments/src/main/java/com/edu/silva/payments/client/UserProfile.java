package com.edu.silva.payments.client;

import java.util.List;
import java.util.UUID;

/**
 * Perfil mínimo do usuário obtido do serviço {@code users} via rota interna.
 * Usado apenas para enriquecer a listagem ADMIN e metadados de cobrança.
 */
public record UserProfile(
        UUID id,
        String username,
        String email,
        List<String> roles,
        String status
) {
    public UserProfile {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
