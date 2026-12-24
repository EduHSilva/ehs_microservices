package com.edu.silva.gateway;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Valida a sessão (status + tokenVersion) consultando o users com cache curto.
 * Falha fechada: se o users estiver indisponível ou sem token interno, o
 * gateway responde 503 em vez de aceitar um token possivelmente revogado.
 */
@Component
public class CachedSessionValidator implements SessionValidator {

    private static final int MAX_CACHE_ENTRIES = 10_000;

    private final UsersSessionClient client;
    private final Duration cacheTtl;
    private final Clock clock;
    private final Map<UUID, CachedSession> cache = new ConcurrentHashMap<>();

    @Autowired
    public CachedSessionValidator(
            UsersSessionClient client,
            @Value("${gateway.session-cache-ttl-seconds:30}") long cacheTtlSeconds
    ) {
        this(client, Duration.ofSeconds(Math.max(cacheTtlSeconds, 0)), Clock.systemUTC());
    }

    CachedSessionValidator(UsersSessionClient client, Duration cacheTtl, Clock clock) {
        this.client = client;
        this.cacheTtl = cacheTtl;
        this.clock = clock;
    }

    @Override
    public Mono<SessionValidationResult> validate(UUID userId, int tokenVersion) {
        if (userId == null) {
            return Mono.just(SessionValidationResult.REVOKED);
        }
        CachedSession cached = getCached(userId);
        if (cached != null) {
            UserSessionSnapshot snapshot = cached.snapshot();
            if (snapshot.isActive() && snapshot.tokenVersion() == tokenVersion) {
                return Mono.just(SessionValidationResult.VALID);
            }
            // Token mais novo que o cache (ex.: troca de senha seguida de novo
            // login): reconsulta em vez de rejeitar uma sessão válida.
            boolean newerToken = snapshot.isActive() && tokenVersion > snapshot.tokenVersion();
            if (!newerToken) {
                return Mono.just(SessionValidationResult.REVOKED);
            }
        }
        return client.fetch(userId)
                .map(snapshot -> {
                    cache(userId, snapshot);
                    return evaluate(snapshot, tokenVersion);
                })
                .defaultIfEmpty(SessionValidationResult.REVOKED)
                .onErrorResume(error -> Mono.just(SessionValidationResult.UNAVAILABLE));
    }

    private SessionValidationResult evaluate(UserSessionSnapshot snapshot, int tokenVersion) {
        if (snapshot == null) {
            return SessionValidationResult.REVOKED;
        }
        return snapshot.isActive() && snapshot.tokenVersion() == tokenVersion
                ? SessionValidationResult.VALID
                : SessionValidationResult.REVOKED;
    }

    private CachedSession getCached(UUID userId) {
        CachedSession entry = cache.get(userId);
        if (entry == null) {
            return null;
        }
        if (!entry.expiresAt().isAfter(clock.instant())) {
            cache.remove(userId, entry);
            return null;
        }
        return entry;
    }

    private void cache(UUID userId, UserSessionSnapshot snapshot) {
        if (cacheTtl.isZero() || cacheTtl.isNegative()) {
            return;
        }
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            Instant now = clock.instant();
            cache.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
            if (cache.size() >= MAX_CACHE_ENTRIES) {
                Iterator<UUID> keys = cache.keySet().iterator();
                while (cache.size() >= MAX_CACHE_ENTRIES && keys.hasNext()) {
                    keys.next();
                    keys.remove();
                }
            }
        }
        cache.put(userId, new CachedSession(snapshot, clock.instant().plus(cacheTtl)));
    }

    private record CachedSession(UserSessionSnapshot snapshot, Instant expiresAt) {
    }
}
