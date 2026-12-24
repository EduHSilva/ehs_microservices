package com.edu.silva.users.domain.dtos.responses;

import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserStatus;

import java.util.UUID;

/**
 * Estado mínimo da sessão consultado pelo gateway para revogar JWTs de
 * produto (bloqueio, troca de senha, mudança de roles, logout-all).
 */
public record InternalUserSessionDTO(
        UUID id,
        UserStatus status,
        int tokenVersion) {

    public static InternalUserSessionDTO from(User user) {
        return new InternalUserSessionDTO(
                user.getId(),
                user.getStatus(),
                user.getTokenVersion());
    }
}
