package com.edu.silva.gateway;

import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.edu.silva.gateway.SessionValidationResult.REVOKED;
import static com.edu.silva.gateway.SessionValidationResult.UNAVAILABLE;
import static com.edu.silva.gateway.SessionValidationResult.VALID;
import static org.assertj.core.api.Assertions.assertThat;

class CachedSessionValidatorTest {

    private static final UUID USER = UUID.randomUUID();

    private CachedSessionValidator validator(UsersSessionClient client, Duration ttl, Clock clock) {
        return new CachedSessionValidator(client, ttl, clock);
    }

    private UsersSessionClient fixed(UserSessionSnapshot snapshot, AtomicInteger calls) {
        return id -> {
            calls.incrementAndGet();
            return Mono.just(snapshot);
        };
    }

    @Test
    void shouldValidateWhenStatusIsOkAndVersionMatches() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 2), calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 2).block()).isEqualTo(VALID);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void shouldRevokeWhenTokenVersionDiffers() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 2), calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 1).block()).isEqualTo(REVOKED);
    }

    @Test
    void shouldRevokeWhenUserIsBlocked() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("BLOCKED", 2), calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 2).block()).isEqualTo(REVOKED);
    }

    @Test
    void shouldRevokeWhenUserWasNotFoundAndCacheNegative() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(UserSessionSnapshot.NOT_FOUND, calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 0).block()).isEqualTo(REVOKED);
        assertThat(validator.validate(USER, 0).block()).isEqualTo(REVOKED);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void shouldFailClosedAndNotCacheWhenUsersIsUnavailable() {
        var calls = new AtomicInteger();
        UsersSessionClient failing = id -> {
            calls.incrementAndGet();
            return Mono.error(new IllegalStateException("users down"));
        };
        var validator = validator(failing, Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 0).block()).isEqualTo(UNAVAILABLE);
        assertThat(validator.validate(USER, 0).block()).isEqualTo(UNAVAILABLE);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void shouldUseCacheWithinTtlAndRefetchAfterExpiry() {
        var calls = new AtomicInteger();
        var clock = new MutableClock();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 1), calls),
                Duration.ofSeconds(30), clock);

        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(calls.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(31));

        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void shouldRefetchWhenPresentedTokenIsNewerThanCachedVersion() {
        var calls = new AtomicInteger();
        var validator = validator(id -> {
            int call = calls.incrementAndGet();
            return Mono.just(new UserSessionSnapshot("OK", call == 1 ? 1 : 2));
        }, Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(validator.validate(USER, 2).block()).isEqualTo(VALID);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void shouldRevokeOlderTokenFromCacheWithoutRefetch() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 2), calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(USER, 2).block()).isEqualTo(VALID);
        assertThat(validator.validate(USER, 1).block()).isEqualTo(REVOKED);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void shouldDisableCacheWhenTtlIsZero() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 1), calls),
                Duration.ZERO, new MutableClock());

        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(validator.validate(USER, 1).block()).isEqualTo(VALID);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void shouldRevokeNullUserWithoutCallingClient() {
        var calls = new AtomicInteger();
        var validator = validator(fixed(new UserSessionSnapshot("OK", 0), calls),
                Duration.ofSeconds(30), new MutableClock());

        assertThat(validator.validate(null, 0).block()).isEqualTo(REVOKED);
        assertThat(calls.get()).isZero();
    }

    private static final class MutableClock extends Clock {

        private Instant instant = Instant.parse("2026-12-23T12:00:00Z");

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
