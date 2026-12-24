package com.edu.silva.common.entitlements;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class CachingEntitlementsClientTest {

    private static final String TOKEN = "super-secret-token";

    private HttpServer server;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastToken = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger delayMillis = new AtomicInteger(0);

    @BeforeEach
    void setUp() throws IOException {
        body.set(freeBody());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/entitlements", exchange -> {
            requests.incrementAndGet();
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            lastPath.set(exchange.getRequestURI().getPath());
            lastToken.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            sleep(delayMillis.get());
            respond(exchange, status.get(), body.get());
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private CachingEntitlementsClient client(MutableClock clock, Duration timeout,
                                             Duration cacheTtl, Duration staleTtl, int maxEntries) {
        return new CachingEntitlementsClient(new EntitlementsClientConfig(
                baseUrl(), TOKEN, timeout, cacheTtl, staleTtl, maxEntries), clock);
    }

    @Test
    void shouldCallPaymentsWithTokenAndUserIdQuery() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID userId = UUID.randomUUID();

        Entitlements result = client.getEntitlements(userId);

        assertThat(requests).hasValue(1);
        assertThat(lastPath.get()).isEqualTo("/internal/entitlements");
        assertThat(lastQuery.get()).isEqualTo("userId=" + userId);
        assertThat(lastToken.get()).isEqualTo(TOKEN);
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.limit("FINANCES", "accountsPf")).isEqualTo(1);
        assertThat(result.hasFeature("FINANCES", "transfers")).isFalse();
    }

    @Test
    void shouldParsePaidPlanWithNullUnlimitedLimits() {
        body.set("""
                {"userId":"%s","apps":{"FINANCES":{"plan":"PAY","features":{
                "memberInvites":true,"transfers":true,"statementImport":true,
                "unlimitedAccounts":true,"unlimitedCards":true},
                "limits":{"accountsPf":null,"accountsPj":null,"cardsPerAccount":null}}}}
                """.formatted(UUID.randomUUID()));
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);

        Entitlements result = client.getEntitlements(UUID.randomUUID());

        AppEntitlement finances = result.app("FINANCES");
        assertThat(finances.isPaid()).isTrue();
        assertThat(finances.hasFeature("transfers")).isTrue();
        assertThat(finances.hasFeature("statementImport")).isTrue();
        assertThat(finances.limit("accountsPf")).isNull();
        assertThat(finances.limit("cardsPerAccount")).isNull();
    }

    @Test
    void shouldUseFiniteLimitsFromPaidPlan() {
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true},
                "limits":{"accountsPf":5,"accountsPj":3,"cardsPerAccount":4}}}}
                """);
        CachingEntitlementsClient client = client(new MutableClock(), Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);

        AppEntitlement finances = client.getEntitlements(UUID.randomUUID()).app("FINANCES");

        assertThat(finances.isPaid()).isTrue();
        assertThat(finances.limit("accountsPf")).isEqualTo(5);
        assertThat(finances.limit("accountsPj")).isEqualTo(3);
        assertThat(finances.limit("cardsPerAccount")).isEqualTo(4);
        assertThat(finances.hasFeature("statementImport")).isFalse();
    }

    @Test
    void shouldServeFromCacheWithinTtlAndRefreshAfterExpiry() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID userId = UUID.randomUUID();

        Entitlements first = client.getEntitlements(userId);
        clock.advance(Duration.ofSeconds(59));
        Entitlements cached = client.getEntitlements(userId);

        assertThat(requests).hasValue(1);
        assertThat(cached).isSameAs(first);

        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true},
                "limits":{"accountsPf":null,"accountsPj":null,"cardsPerAccount":null}}}}
                """);
        clock.advance(Duration.ofSeconds(2));
        Entitlements refreshed = client.getEntitlements(userId);

        assertThat(requests).hasValue(2);
        assertThat(refreshed.app("FINANCES").isPaid()).isTrue();
        assertThat(refreshed.hasFeature("FINANCES", "transfers")).isTrue();
    }

    @Test
    void shouldFallbackToLastKnownOnFailureWithinStaleTtl() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID userId = UUID.randomUUID();
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true},
                "limits":{"accountsPf":null,"accountsPj":null,"cardsPerAccount":null}}}}
                """);

        Entitlements initial = client.getEntitlements(userId);
        assertThat(initial.app("FINANCES").isPaid()).isTrue();

        status.set(503);
        clock.advance(Duration.ofSeconds(61));
        Entitlements stale = client.getEntitlements(userId);

        assertThat(requests).hasValue(2);
        assertThat(stale.app("FINANCES").isPaid()).isTrue();
        assertThat(stale.hasFeature("FINANCES", "transfers")).isTrue();
    }

    @Test
    void shouldReuseStaleCacheOnNetworkErrorAndTimeout() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofMillis(150),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID userId = UUID.randomUUID();
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true}}}}
                """);

        client.getEntitlements(userId);
        clock.advance(Duration.ofSeconds(61));
        delayMillis.set(600);
        Entitlements stale = client.getEntitlements(userId);

        assertThat(stale.app("FINANCES").isPaid()).isTrue();
        assertThat(stale.hasFeature("FINANCES", "transfers")).isTrue();
    }

    @Test
    void shouldReturnFreeAfterStaleTtlExpires() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID userId = UUID.randomUUID();
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true}}}}
                """);

        assertThat(client.getEntitlements(userId).app("FINANCES").isPaid()).isTrue();
        status.set(500);
        clock.advance(Duration.ofHours(24).plusSeconds(1));
        Entitlements expired = client.getEntitlements(userId);

        assertThat(expired.app("FINANCES").isFree()).isTrue();
        assertThat(expired.hasFeature("FINANCES", "transfers")).isFalse();
        assertThat(expired.limit("FINANCES", "accountsPf")).isEqualTo(1);
        assertThat(client.cachedEntries()).isZero();
    }

    @Test
    void shouldReturnFreeWhenPaymentsNeverResponded() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        status.set(403);

        Entitlements result = client.getEntitlements(UUID.randomUUID());

        assertThat(requests).hasValue(1);
        assertThat(result.app("FINANCES").isFree()).isTrue();
        assertThat(result.hasFeature("FINANCES", "transfers")).isFalse();
        assertThat(result.limit("FINANCES", "accountsPf")).isEqualTo(1);
        assertThat(client.cachedEntries()).isZero();
    }

    @Test
    void shouldReturnFreeWhenResponseIsMalformed() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);

        body.set("not-json");
        assertThat(client.getEntitlements(UUID.randomUUID()).app("FINANCES").isFree()).isTrue();

        body.set("{\"apps\":[]}");
        assertThat(client.getEntitlements(UUID.randomUUID()).app("FINANCES").isFree()).isTrue();

        body.set("{}");
        assertThat(client.getEntitlements(UUID.randomUUID()).app("FINANCES").isFree()).isTrue();

        assertThat(client.cachedEntries()).isZero();
    }

    @Test
    void shouldKeepFreeDefaultsWhenFreeResponseIsIncomplete() {
        body.set("""
                {"apps":{"FINANCES":{"plan":"FREE","features":{"transfers":false}}}}
                """);
        CachingEntitlementsClient client = client(new MutableClock(), Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);

        AppEntitlement finances = client.getEntitlements(UUID.randomUUID()).app("FINANCES");

        assertThat(finances.isFree()).isTrue();
        assertThat(finances.hasFeature("transfers")).isFalse();
        assertThat(finances.limit("accountsPf")).isEqualTo(1);
        assertThat(finances.limit("accountsPj")).isEqualTo(1);
        assertThat(finances.limit("cardsPerAccount")).isEqualTo(1);
    }

    @Test
    void shouldTreatUnknownPlanOrAppAsFree() {
        body.set("""
                {"apps":{"FINANCES":{"plan":"CUSTOM","features":{"transfers":true}},
                "OTHER":{"plan":"PAY","features":{"x":true}}}}
                """);
        CachingEntitlementsClient client = client(new MutableClock(), Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);

        Entitlements result = client.getEntitlements(UUID.randomUUID());

        assertThat(result.app("FINANCES").isPaid()).isFalse();
        assertThat(result.hasFeature("FINANCES", "transfers")).isFalse();
        assertThat(result.limit("FINANCES", "accountsPf")).isEqualTo(1);
        assertThat(result.app("OTHER").isPaid()).isTrue();
    }

    @Test
    void shouldDisableRemoteCallsAndReturnFreeWhenNotConfigured() {
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true}}}}
                """);
        CachingEntitlementsClient client = new CachingEntitlementsClient(
                new EntitlementsClientConfig(baseUrl(), " ", null, null, null, 10), new MutableClock());

        Entitlements result = client.getEntitlements(UUID.randomUUID());

        assertThat(requests).hasValue(0);
        assertThat(result.app("FINANCES").isFree()).isTrue();
        assertThat(client.getEntitlements(null).app("FINANCES").isFree()).isTrue();
        assertThat(client.getEntitlements(null).userId()).isNull();
    }

    @Test
    void shouldHandleNullConfigAndBoundCacheEntriesLru() {
        CachingEntitlementsClient unconfigured = new CachingEntitlementsClient(null, new MutableClock());
        assertThat(unconfigured.getEntitlements(UUID.randomUUID()).app("FINANCES").isFree()).isTrue();

        MutableClock clock = new MutableClock();
        CachingEntitlementsClient bounded = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 2);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();

        bounded.getEntitlements(first);
        bounded.getEntitlements(second);
        bounded.getEntitlements(first); // refresh LRU; second é o mais antigo
        bounded.getEntitlements(third);

        assertThat(bounded.cachedEntries()).isEqualTo(2);
        bounded.getEntitlements(first); // ainda em cache
        assertThat(requests).hasValue(3);
        bounded.getEntitlements(second); // foi evictado pelo limite
        assertThat(requests).hasValue(4);
    }

    @Test
    void shouldExpireStaleEntriesOnNewFetches() {
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        UUID oldUser = UUID.randomUUID();
        UUID newUser = UUID.randomUUID();

        client.getEntitlements(oldUser);
        clock.advance(Duration.ofHours(25));
        client.getEntitlements(newUser);

        assertThat(client.cachedEntries()).isEqualTo(1);
    }

    @Test
    void shouldNotLogTokenOrBody() {
        body.set("""
                {"apps":{"FINANCES":{"plan":"PAY","features":{"transfers":true}}}}
                """);
        MutableClock clock = new MutableClock();
        CachingEntitlementsClient client = client(clock, Duration.ofSeconds(2),
                Duration.ofSeconds(60), Duration.ofHours(24), 10);
        List<String> messages = new ArrayList<>();
        java.util.logging.Logger logger = java.util.logging.Logger.getLogger(
                CachingEntitlementsClient.class.getName());
        java.util.logging.Handler handler = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                messages.add(String.valueOf(record.getMessage()));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            status.set(500);
            client.getEntitlements(UUID.randomUUID());
        } finally {
            logger.removeHandler(handler);
        }
        assertThat(messages).noneMatch(message -> message.contains(TOKEN));
    }

    private static String freeBody() {
        return """
                {"userId":"00000000-0000-0000-0000-000000000000","apps":{"FINANCES":{
                "plan":"FREE","features":{"memberInvites":false,"transfers":false,
                "statementImport":false,"unlimitedAccounts":false,"unlimitedCards":false},
                "limits":{"accountsPf":1,"accountsPj":1,"cardsPerAccount":1}}}}
                """;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        try {
            exchange.sendResponseHeaders(status, bytes.length);
        } catch (IOException ignored) {
            // cliente pode ter abortado por timeout
        }
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        } catch (IOException ignored) {
            // cliente pode ter abortado por timeout
        }
        exchange.close();
    }

    private static void sleep(int millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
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
            return now;
        }
    }
}
