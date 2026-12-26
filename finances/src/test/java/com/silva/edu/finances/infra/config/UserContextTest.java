package com.silva.edu.finances.infra.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserContextTest {

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void storesAndReturnsCurrentUser() {
        UUID userId = UUID.randomUUID();

        UserContext.setUser(userId);

        assertThat(UserContext.getUser()).isEqualTo(userId);
    }

    @Test
    void failsWhenNoUserIsAvailable() {
        assertThatThrownBy(UserContext::getUser)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Authenticated user is not available");
    }

    @Test
    void clearsCurrentUser() {
        UserContext.setUser(UUID.randomUUID());

        UserContext.clear();

        assertThatThrownBy(UserContext::getUser)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Authenticated user is not available");
    }

    @Test
    void parsesRolesHeaderTrimsAndNormalizesCase() {
        UserContext.setUser(UUID.randomUUID());
        UserContext.setRoles(" finances , admin , ");

        assertThat(UserContext.getRoles()).containsExactlyInAnyOrder("FINANCES", "ADMIN");
        assertThat(UserContext.isAdmin()).isTrue();
    }

    @Test
    void isNotAdminWithoutAdminRoleOrBlankHeader() {
        UserContext.setRoles("FINANCES");
        assertThat(UserContext.isAdmin()).isFalse();

        UserContext.setRoles("  ,  ");
        assertThat(UserContext.getRoles()).isEmpty();
        assertThat(UserContext.isAdmin()).isFalse();

        UserContext.setRoles((String) null);
        assertThat(UserContext.getRoles()).isEmpty();
    }

    @Test
    void setUserClearsPreviousRolesAndClearRemovesRoles() {
        UserContext.setRoles("ADMIN");
        UserContext.setUser(UUID.randomUUID());
        assertThat(UserContext.isAdmin()).isFalse();

        UserContext.setRoles("ADMIN");
        UserContext.clear();
        assertThat(UserContext.getRoles()).isEmpty();
        assertThat(UserContext.isAdmin()).isFalse();
    }
}
