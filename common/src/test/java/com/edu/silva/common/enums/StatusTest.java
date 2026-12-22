package com.edu.silva.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatusTest {

    @Test
    void shouldContainAllExpectedValues() {
        assertThat(Status.values()).containsExactly(
                Status.ACTIVE,
                Status.INACTIVE,
                Status.DELETED);
    }

    @Test
    void shouldResolveByName() {
        assertThat(Status.valueOf("ACTIVE")).isEqualTo(Status.ACTIVE);
        assertThat(Status.valueOf("INACTIVE")).isEqualTo(Status.INACTIVE);
        assertThat(Status.valueOf("DELETED")).isEqualTo(Status.DELETED);
    }
}
