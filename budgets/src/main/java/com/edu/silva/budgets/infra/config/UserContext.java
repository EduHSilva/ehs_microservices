package com.edu.silva.budgets.infra.config;

import com.edu.silva.common.enums.AppScope;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public class UserContext {
    private static final ThreadLocal<UUID> currentUser = new ThreadLocal<>();
    private static final ThreadLocal<Set<String>> currentRoles = new ThreadLocal<>();

    public static void setUser(UUID userId) {
        currentUser.set(userId);
        currentRoles.remove();
    }

    public static UUID getUser() {
        return currentUser.get();
    }

    public static void setRoles(Collection<String> roles) {
        if (roles == null || roles.isEmpty()) {
            currentRoles.remove();
            return;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String role : roles) {
            if (role != null && !role.isBlank()) {
                normalized.add(role.trim().toUpperCase(Locale.ROOT));
            }
        }
        if (normalized.isEmpty()) {
            currentRoles.remove();
        } else {
            currentRoles.set(Collections.unmodifiableSet(normalized));
        }
    }

    public static void setRoles(String rolesHeader) {
        if (rolesHeader == null || rolesHeader.isBlank()) {
            currentRoles.remove();
            return;
        }
        setRoles(Arrays.asList(rolesHeader.split(",")));
    }

    public static Set<String> getRoles() {
        Set<String> roles = currentRoles.get();
        return roles == null ? Collections.emptySet() : roles;
    }

    public static boolean isAdmin() {
        return getRoles().contains(AppScope.ADMIN_ROLE);
    }

    public static void clear() {
        currentUser.remove();
        currentRoles.remove();
    }
}
