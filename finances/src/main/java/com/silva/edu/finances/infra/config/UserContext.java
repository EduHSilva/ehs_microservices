package com.silva.edu.finances.infra.config;

import com.edu.silva.common.enums.AppScope;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class UserContext {
    private static final ThreadLocal<UUID> CURRENT_USER = new ThreadLocal<>();
    private static final ThreadLocal<Set<String>> CURRENT_ROLES = new ThreadLocal<>();

    private UserContext() {}

    public static void setUser(UUID userId) {
        CURRENT_USER.set(userId);
        CURRENT_ROLES.remove();
    }

    public static UUID getUser() {
        UUID userId = CURRENT_USER.get();
        if (userId == null) {
            throw new IllegalStateException("Authenticated user is not available");
        }
        return userId;
    }

    /** Roles recebidas no header {@code X-User-Roles} do gateway (normalizadas em maiúsculas). */
    public static void setRoles(Collection<String> roles) {
        if (roles == null || roles.isEmpty()) {
            CURRENT_ROLES.remove();
            return;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String role : roles) {
            if (role != null && !role.isBlank()) {
                normalized.add(role.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (normalized.isEmpty()) {
            CURRENT_ROLES.remove();
        } else {
            CURRENT_ROLES.set(Collections.unmodifiableSet(normalized));
        }
    }

    public static void setRoles(String rolesHeader) {
        if (rolesHeader == null || rolesHeader.isBlank()) {
            CURRENT_ROLES.remove();
            return;
        }
        setRoles(Arrays.asList(rolesHeader.split(",")));
    }

    public static Set<String> getRoles() {
        Set<String> roles = CURRENT_ROLES.get();
        return roles == null ? Collections.emptySet() : roles;
    }

    public static boolean isAdmin() {
        return getRoles().contains(AppScope.ADMIN_ROLE);
    }

    public static void clear() {
        CURRENT_USER.remove();
        CURRENT_ROLES.remove();
    }
}
