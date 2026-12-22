package com.edu.silva.assistant.client;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientExceptionsTest {

    @Test
    void shouldExposeGroqStatusAndRetryableFlag() {
        GroqException tooMany = new GroqException(429, "rate limited");
        GroqException badRequest = new GroqException(400, "bad request");
        GroqException serverError = new GroqException(500, "server error");
        GroqException unavailable = new GroqException(503, "unavailable");

        assertThat(tooMany.status()).isEqualTo(429);
        assertThat(tooMany.getMessage()).isEqualTo("rate limited");
        assertThat(tooMany.retryable()).isTrue();
        assertThat(badRequest.retryable()).isFalse();
        assertThat(serverError.retryable()).isFalse();
        assertThat(unavailable.retryable()).isFalse();
    }

    @Test
    void shouldExposeFinancesExceptionMessages() {
        assertThat(new FinancesAccessException("finances access denied"))
                .hasMessage("finances access denied");
        assertThat(new FinancesUnavailableException(503))
                .hasMessage("finances returned 503");
    }
}
