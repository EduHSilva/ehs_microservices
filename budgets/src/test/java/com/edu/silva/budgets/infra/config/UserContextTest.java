package com.edu.silva.budgets.infra.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UserContextTest {

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldStoreAndRetrieveUser() {
        UUID userId = UUID.randomUUID();
        assertThat(UserContext.getUser()).isNull();

        UserContext.setUser(userId);

        assertThat(UserContext.getUser()).isEqualTo(userId);
    }

    @Test
    void shouldClearCurrentUser() {
        UserContext.setUser(UUID.randomUUID());

        UserContext.clear();

        assertThat(UserContext.getUser()).isNull();
    }

    @Test
    void shouldOverridePreviousUser() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UserContext.setUser(first);

        UserContext.setUser(second);

        assertThat(UserContext.getUser()).isEqualTo(second);
    }

    @Test
    void shouldNormalizeRolesAndIdentifyAdmin() {
        UserContext.setRoles(" budgets , admin , ");

        assertThat(UserContext.getRoles()).containsExactly("BUDGETS", "ADMIN");
        assertThat(UserContext.isAdmin()).isTrue();
    }

    @Test
    void shouldClearRolesWhenUserChangesOrContextCleared() {
        UserContext.setUser(UUID.randomUUID());
        UserContext.setRoles("ADMIN");
        assertThat(UserContext.isAdmin()).isTrue();

        UserContext.setUser(UUID.randomUUID());
        assertThat(UserContext.getRoles()).isEmpty();
        assertThat(UserContext.isAdmin()).isFalse();

        UserContext.setRoles("BUDGETS");
        UserContext.clear();
        assertThat(UserContext.getRoles()).isEmpty();
        assertThat(UserContext.isAdmin()).isFalse();
    }

    @Test
    void shouldIgnoreBlankRoles() {
        UserContext.setRoles(List.of(" ", "BUDGETS"));

        assertThat(UserContext.getRoles()).containsExactly("BUDGETS");
        UserContext.setRoles("  ");
        assertThat(UserContext.isAdmin()).isFalse();
    }
}
