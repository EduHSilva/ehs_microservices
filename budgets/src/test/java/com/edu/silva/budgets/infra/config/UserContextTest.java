package com.edu.silva.budgets.infra.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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
}
