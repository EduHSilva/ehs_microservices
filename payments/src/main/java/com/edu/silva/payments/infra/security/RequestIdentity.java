package com.edu.silva.payments.infra.security;

import com.edu.silva.payments.exceptions.PaymentExceptions;
import jakarta.servlet.http.HttpServletRequest;

import java.util.UUID;

/**
 * Identidade do usuário injetada pelo gateway ({@code X-User-ID} /
 * {@code X-User-Roles}). Nunca aceita userId de corpo/query em rotas de usuário.
 */
public final class RequestIdentity {

    public static final String USER_ID_HEADER = "X-User-ID";
    public static final String USER_ROLES_HEADER = "X-User-Roles";
    public static final String ADMIN_ROLE = "ADMIN";
    public static final String UNAUTHORIZED_MESSAGE = "Não autenticado";
    public static final String FORBIDDEN_MESSAGE = "Acesso restrito a administradores";

    private RequestIdentity() {
    }

    public static UUID requireUserId(HttpServletRequest request) {
        String raw = request == null ? null : request.getHeader(USER_ID_HEADER);
        UUID userId = parseUuid(raw);
        if (userId == null) {
            throw new PaymentExceptions.UnauthorizedException(UNAUTHORIZED_MESSAGE);
        }
        return userId;
    }

    public static boolean hasAdminRole(HttpServletRequest request) {
        String raw = request == null ? null : request.getHeader(USER_ROLES_HEADER);
        if (raw == null || raw.isBlank()) {
            return false;
        }
        for (String token : raw.split(",")) {
            if (ADMIN_ROLE.equalsIgnoreCase(token.trim())) {
                return true;
            }
        }
        return false;
    }

    public static UUID requireAdmin(HttpServletRequest request) {
        UUID userId = requireUserId(request);
        if (!hasAdminRole(request)) {
            throw new PaymentExceptions.ForbiddenException(FORBIDDEN_MESSAGE);
        }
        return userId;
    }

    public static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
