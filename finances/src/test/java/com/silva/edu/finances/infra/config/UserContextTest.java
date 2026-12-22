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
}
