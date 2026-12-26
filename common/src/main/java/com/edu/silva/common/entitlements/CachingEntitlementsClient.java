package com.edu.silva.common.entitlements;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Cliente HTTP de {@code GET /internal/entitlements?userId=} do {@code payments}
 * com cache local em memória (sem Redis) e fallback resiliente:
 *
 * <ul>
 *   <li>cache curto por usuário ({@code cacheTtl}, padrão 60 s);</li>
 *   <li>falha de rede/timeout/HTTP/parse usa o último valor conhecido por até
 *       {@code staleTtl} (padrão 24 h);</li>
 *   <li>sem cache válido (ou sem {@code baseUrl}/token configurados), trata como
 *       FREE conforme o contrato do {@code payments};</li>
 *   <li>cache limitado em {@code maxEntries} com evicção LRU e remoção de entradas
 *       vencidas além do {@code staleTtl}, evitando crescimento ilimitado.</li>
 * </ul>
 *
 * <p>Nunca lança exceção de integração para o chamador: indisponibilidade vira
 * fallback seguro (cache stale ou FREE).</p>
 */
public class CachingEntitlementsClient implements EntitlementsClient {

    private static final Logger LOG = Logger.getLogger(CachingEntitlementsClient.class.getName());
    private static final String TOKEN_HEADER = "X-Internal-Token";
    private static final String ENTITLEMENTS_PATH = "/internal/entitlements";

    private final EntitlementsClientConfig config;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Map<UUID, CacheEntry> cache;

    record CacheEntry(Entitlements entitlements, long fetchedAtMillis) {
    }

    public CachingEntitlementsClient(EntitlementsClientConfig config) {
        this(config, Clock.systemUTC());
    }

    public CachingEntitlementsClient(EntitlementsClientConfig config, Clock clock) {
        this.config = config == null
                ? new EntitlementsClientConfig(null, null)
                : config;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.objectMapper = new ObjectMapper();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(this.config.requestTimeout())
                .build();
        this.cache = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, CacheEntry> eldest) {
                return size() > CachingEntitlementsClient.this.config.maxEntries();
            }
        };
    }

    @Override
    public Entitlements getEntitlements(UUID userId) {
        if (userId == null) {
            return Entitlements.free(null);
        }
        long now = clock.millis();
        CacheEntry cached = getCached(userId);
        if (cached != null && isFresh(cached, now)) {
            return cached.entitlements();
        }
        if (!config.hasEndpoint()) {
            return staleOrFree(userId, cached, now);
        }
        try {
            Entitlements fetched = fetch(userId);
            putCached(userId, new CacheEntry(fetched, clock.millis()));
            return fetched;
        } catch (RuntimeException ex) {
            LOG.log(Level.FINE, "payments entitlements unavailable; using cache/free fallback", ex);
            return staleOrFree(userId, cached, now);
        }
    }

    private boolean isFresh(CacheEntry entry, long now) {
        return now - entry.fetchedAtMillis() < config.cacheTtl().toMillis();
    }

    private Entitlements staleOrFree(UUID userId, CacheEntry cached, long now) {
        if (cached != null) {
            long age = now - cached.fetchedAtMillis();
            long staleMillis = config.staleTtl().toMillis();
            if (staleMillis > 0 && age <= staleMillis) {
                return cached.entitlements();
            }
            evict(userId, cached);
        }
        return Entitlements.free(userId);
    }

    private Entitlements fetch(UUID userId) {
        String url = config.baseUrl() + ENTITLEMENTS_PATH + "?userId="
                + URLEncoder.encode(userId.toString(), StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(config.requestTimeout())
                .header("Accept", "application/json")
                .header(TOKEN_HEADER, config.internalToken())
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while fetching entitlements", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to fetch entitlements", ex);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("Unexpected entitlements status: " + response.statusCode());
        }
        return parse(userId, response.body());
    }

    private Entitlements parse(UUID userId, String body) {
        try {
            JsonNode root = body == null ? null : objectMapper.readTree(body);
            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException("Invalid entitlements body");
            }
            JsonNode appsNode = root.get("apps");
            if (appsNode == null || !appsNode.isObject()) {
                throw new IllegalArgumentException("Missing apps in entitlements body");
            }
            Map<String, AppEntitlement> apps = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = appsNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                apps.put(entry.getKey(), parseApp(entry.getKey(), entry.getValue()));
            }
            return new Entitlements(userId, apps);
        } catch (IOException | IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid entitlements payload", ex);
        }
    }

    private AppEntitlement parseApp(String appName, JsonNode node) {
        AppEntitlement free = Entitlements.freeApp(appName);
        if (node == null || !node.isObject()) {
            return free;
        }
        String plan = text(node.get("plan"));
        if (plan == null) {
            return free;
        }
        if (!AppEntitlement.PLAN_PAY.equalsIgnoreCase(plan)) {
            // Plano FREE/desconhecido nunca vira "ilimitado": usa os padrões FREE do contrato.
            return free;
        }
        Map<String, Boolean> features = new LinkedHashMap<>();
        Map<String, Integer> limits = new LinkedHashMap<>();
        readFeatures(node.get("features"), features);
        readLimits(node.get("limits"), limits);
        return new AppEntitlement(AppEntitlement.PLAN_PAY, features, limits);
    }

    private void readFeatures(JsonNode node, Map<String, Boolean> target) {
        if (node == null || !node.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            JsonNode value = entry.getValue();
            if (value != null && value.isBoolean()) {
                target.put(entry.getKey(), value.booleanValue());
            }
        }
    }

    private void readLimits(JsonNode node, Map<String, Integer> target) {
        if (node == null || !node.isObject()) {
            return;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            JsonNode value = entry.getValue();
            if (value == null || value.isNull()) {
                target.put(entry.getKey(), null);
            } else if (value.isIntegralNumber()) {
                target.put(entry.getKey(), value.intValue());
            }
        }
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull() || !node.isTextual()) {
            return null;
        }
        String value = node.asText();
        return value == null || value.isBlank() ? null : value.trim();
    }

    private CacheEntry getCached(UUID userId) {
        synchronized (cache) {
            return cache.get(userId);
        }
    }

    private void putCached(UUID userId, CacheEntry entry) {
        synchronized (cache) {
            long now = entry.fetchedAtMillis();
            long staleMillis = config.staleTtl().toMillis();
            if (staleMillis >= 0) {
                cache.entrySet().removeIf(cached -> now - cached.getValue().fetchedAtMillis() > staleMillis);
            }
            cache.put(userId, entry);
        }
    }

    private void evict(UUID userId, CacheEntry expected) {
        synchronized (cache) {
            if (cache.get(userId) == expected) {
                cache.remove(userId);
            }
        }
    }

    /** Quantidade de usuários atualmente em cache (observabilidade/testes). */
    int cachedEntries() {
        synchronized (cache) {
            return cache.size();
        }
    }
}
