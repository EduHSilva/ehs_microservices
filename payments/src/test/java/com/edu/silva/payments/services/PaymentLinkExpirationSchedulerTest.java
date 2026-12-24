package com.edu.silva.payments.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PaymentLinkExpirationSchedulerTest {

    @Mock
    private PaymentService paymentService;

    private static final Instant NOW = Instant.parse("2026-06-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void shouldExpireLinksOlderThanConfiguredTtl() {
        PaymentLinkExpirationScheduler scheduler =
                new PaymentLinkExpirationScheduler(paymentService, 7, FIXED_CLOCK);
        Instant expectedCutoff = NOW.minusSeconds(7L * 24 * 60 * 60);

        scheduler.expireStaleLinks();

        verify(paymentService).expireActiveLinksBefore(expectedCutoff);
    }

    @Test
    void shouldDisableExpirationWhenTtlIsZeroOrNegative() {
        new PaymentLinkExpirationScheduler(paymentService, 0, FIXED_CLOCK).expireStaleLinks();
        new PaymentLinkExpirationScheduler(paymentService, -1, FIXED_CLOCK).expireStaleLinks();

        verifyNoInteractions(paymentService);
    }
}
