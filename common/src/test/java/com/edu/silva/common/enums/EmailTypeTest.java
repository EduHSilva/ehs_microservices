package com.edu.silva.common.enums;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTypeTest {

    @Test
    void shouldContainAllExpectedValues() {
        assertThat(EmailType.values()).containsExactly(
                EmailType.NEW_USER,
                EmailType.APP_ACCESS,
                EmailType.PASSWORD_RESET,
                EmailType.FITNESS_INVITE,
                EmailType.FINANCES_ACCOUNT_INVITE,
                EmailType.FINANCES_ACCOUNT_REMOVED);
    }

    @Test
    void shouldResolveByName() {
        assertThat(EmailType.valueOf("NEW_USER")).isEqualTo(EmailType.NEW_USER);
        assertThat(EmailType.valueOf("FINANCES_ACCOUNT_REMOVED"))
                .isEqualTo(EmailType.FINANCES_ACCOUNT_REMOVED);
    }
}
