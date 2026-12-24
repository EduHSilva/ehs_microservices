package com.edu.silva.common.entitlements;

import java.time.Duration;

/**
 * Configuração do cliente HTTP de entitlements.
 *
 * <p>{@code baseUrl} ou {@code internalToken} em branco desabilitam a chamada
 * ao {@code payments} (o cliente responde FREE sem fazer rede).</p>
 *
 * @param baseUrl        URL base do {@code payments} (ex.: {@code http://payments:8282})
 * @param internalToken  valor do header {@code X-Internal-Token}
 * @param requestTimeout timeout de conexão/requisição (padrão 3 s)
 * @param cacheTtl       validade do cache curto por usuário (padrão 60 s)
 * @param staleTtl       tempo máximo de uso do último valor conhecido em falha (padrão 24 h)
 * @param maxEntries     máximo de usuários em cache na instância (padrão 10.000, LRU)
 */
public record EntitlementsClientConfig(
        String baseUrl,
        String internalToken,
        Duration requestTimeout,
        Duration cacheTtl,
        Duration staleTtl,
        int maxEntries
) {

    public static final String DEFAULT_BASE_URL = "http://localhost:8282";
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(3);
    public static final Duration DEFAULT_CACHE_TTL = Duration.ofSeconds(60);
    public static final Duration DEFAULT_STALE_TTL = Duration.ofHours(24);
    public static final int DEFAULT_MAX_ENTRIES = 10_000;

    public EntitlementsClientConfig {
        baseUrl = normalizeBaseUrl(baseUrl);
        internalToken = internalToken == null || internalToken.isBlank() ? null : internalToken.trim();
        requestTimeout = requestTimeout == null || requestTimeout.isZero() || requestTimeout.isNegative()
                ? DEFAULT_REQUEST_TIMEOUT : requestTimeout;
        cacheTtl = cacheTtl == null || cacheTtl.isNegative() ? DEFAULT_CACHE_TTL : cacheTtl;
        staleTtl = staleTtl == null || staleTtl.isNegative() ? DEFAULT_STALE_TTL : staleTtl;
        maxEntries = maxEntries <= 0 ? DEFAULT_MAX_ENTRIES : maxEntries;
    }

    /** Configuração com os padrões de timeout e cache. */
    public EntitlementsClientConfig(String baseUrl, String internalToken) {
        this(baseUrl, internalToken, DEFAULT_REQUEST_TIMEOUT, DEFAULT_CACHE_TTL,
                DEFAULT_STALE_TTL, DEFAULT_MAX_ENTRIES);
    }

    public boolean hasEndpoint() {
        return baseUrl != null && internalToken != null;
    }

    private static String normalizeBaseUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? null : trimmed;
    }
}
