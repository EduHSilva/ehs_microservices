package com.edu.silva.assistant.service;

import com.edu.silva.assistant.config.AssistantProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuotaServiceTest {

    private QuotaService quota(int perUser, int global) {
        return new QuotaService(new AssistantProperties(null, null, null,
                new AssistantProperties.Quota(perUser, global)));
    }

    @Test
    void shouldReleaseQuotaAndRestoreRemaining() {
        QuotaService service = quota(2, 10);

        assertThat(service.tryAcquire("u1")).isTrue();
        assertThat(service.tryAcquire("u1")).isTrue();
        assertThat(service.tryAcquire("u1")).isFalse();
        assertThat(service.remaining("u1")).isZero();

        service.release("u1");

        assertThat(service.remaining("u1")).isEqualTo(1);
        assertThat(service.tryAcquire("u1")).isTrue();
    }

    @Test
    void shouldEnforceGlobalDailyLimit() {
        QuotaService service = quota(5, 1);

        assertThat(service.tryAcquire("u1")).isTrue();
        assertThat(service.tryAcquire("u2")).isFalse();

        service.release("u1");

        assertThat(service.tryAcquire("u2")).isTrue();
    }
}
