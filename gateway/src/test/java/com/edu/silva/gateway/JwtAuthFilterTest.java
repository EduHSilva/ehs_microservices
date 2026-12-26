package com.edu.silva.gateway;

import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    private static final String USER_ID = "11111111-1111-1111-1111-111111111111";

    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private DecodedJWT jwt;
    @Mock
    private Claim rolesClaim;
    @Mock
    private Claim verClaim;
    @Mock
    private SessionValidator sessionValidator;

    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthFilter(jwtUtil, sessionValidator);
        lenient().when(sessionValidator.validate(any(), anyInt()))
                .thenReturn(Mono.just(SessionValidationResult.VALID));
    }

    private MockServerWebExchange exchange(String path, String service, String authorization, String... extraHeaders) {
        var builder = MockServerHttpRequest.get(path);
        if (authorization != null) {
            builder.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        for (int i = 0; i + 1 < extraHeaders.length; i += 2) {
            builder.header(extraHeaders[i], extraHeaders[i + 1]);
        }
        MockServerWebExchange exchange = MockServerWebExchange.from(builder.build());
        Route route = mock(Route.class);
        when(route.getUri()).thenReturn(URI.create("lb://" + service));
        exchange.getAttributes().put(GATEWAY_ROUTE_ATTR, route);
        return exchange;
    }

    private void stubToken(String token, String subject, List<String> roles, List<String> audience) {
        lenient().when(jwtUtil.validateToken(token)).thenReturn(jwt);
        lenient().when(jwt.getSubject()).thenReturn(subject);
        lenient().when(jwt.getClaim("roles")).thenReturn(rolesClaim);
        lenient().when(rolesClaim.asList(String.class)).thenReturn(roles);
        lenient().when(jwt.getAudience()).thenReturn(audience);
    }

    @Test
    void shouldRunBeforeRouteRewriteFilters() {
        assertThat(filter.getOrder()).isLessThan(0);
    }

    @Test
    void shouldReturnUnauthorizedWhenAuthorizationHeaderIsMissing() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidWhenTokenWasIssuedForAnotherApp() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("STUDY"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidWhenUserLacksRoleForTheApp() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("STUDY"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowConfirmationLinkWithoutTokenAndStripIdentityHeaders() {
        MockServerWebExchange exchange = exchange(
                "/users/confirm/00000000-0000-0000-0000-000000000000",
                "users", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
    }

    @Test
    void shouldAllowPublicBudgetApprovalWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/budgets/budgets/public/abc-token", "budgets", null,
                "X-User-ID", "forged");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID")).isNull();
    }

    @Test
    void shouldRequireTokenForProtectedAuthEndpoint() {
        MockServerWebExchange exchange = exchange("/users/auth/me", "users", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidTasksWhenTokenIsFromAnotherApp() {
        MockServerWebExchange exchange = exchange("/tasks", "tasks", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldInjectIdentityHeadersAndOverrideClientScope() {
        MockServerWebExchange exchange = exchange(
                "/tasks", "tasks", "Bearer token",
                "X-User-ID", "forged", "X-App-Scope", "ADMIN");
        stubToken("token", USER_ID, List.of("BUDGETS"), List.of("BUDGETS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isEqualTo(USER_ID);
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isEqualTo("BUDGETS");
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isEqualTo("BUDGETS");
    }

    @Test
    void shouldHideInternalRoutesEvenWithAValidToken() {
        MockServerWebExchange exchange = exchange("/users/internal/profiles", "users", "Bearer token");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowStripeWebhookWithoutTokenOnPaymentsAndStripIdentity() {
        MockServerWebExchange exchange = exchange(
                "/payments/webhooks/stripe", "payments", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN", "X-App-Scope", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isNull();
    }

    @Test
    void shouldAllowStripeConnectWebhookWithoutTokenOnPayments() {
        MockServerWebExchange exchange = exchange(
                "/payments/webhooks/stripe/connect", "payments", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN", "X-App-Scope", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isNull();
    }

    @Test
    void shouldAllowStrippedStripeConnectWebhookWithoutTokenOnPayments() {
        MockServerWebExchange exchange = exchange("/webhooks/stripe/connect", "payments", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
    }

    @Test
    void shouldNotTreatStripeWebhookPathAsPublicOnAnotherService() {
        MockServerWebExchange exchange = exchange("/payments/webhooks/stripe", "finances", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldKeepNonWebhookPaymentsRouteProtected() {
        MockServerWebExchange exchange = exchange("/payments/payment-links", "payments", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldHidePaymentsInternalRoutesEvenWithValidToken() {
        MockServerWebExchange exchange = exchange(
                "/payments/internal/payment-links", "payments", "Bearer token");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldHidePaymentsInternalEntitlementsEvenWithValidToken() {
        MockServerWebExchange exchange = exchange(
                "/payments/internal/entitlements", "payments", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("FINANCES"));

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldForbidPaymentsAdminWithoutAdminRole() {
        MockServerWebExchange exchange = exchange(
                "/payments/admin/subscriptions", "payments", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowPaymentsAdminWithAdminRole() {
        MockServerWebExchange exchange = exchange(
                "/payments/admin/subscriptions", "payments", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-Roles"))
                .isEqualTo("ADMIN");
    }

    @Test
    void shouldDetectPaymentsAdminRouteByRouteId() {
        MockServerWebExchange exchange = exchangeWithRouteId(
                "/billing/admin/subscriptions", "billing", "payments", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowAuthenticatedPaymentsUserRoutesWithoutAppScope() {
        MockServerWebExchange exchange = exchange(
                "/payments/subscriptions/me", "payments", "Bearer token");
        stubToken("token", USER_ID, List.of("USER"), List.of("BUDGETS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
    }

    private MockServerWebExchange exchangeWithRouteId(
            String path, String service, String routeId, String authorization) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get(path)
                        .header(HttpHeaders.AUTHORIZATION, authorization)
                        .build());
        Route route = mock(Route.class);
        when(route.getUri()).thenReturn(URI.create("lb://" + service));
        when(route.getId()).thenReturn(routeId);
        exchange.getAttributes().put(GATEWAY_ROUTE_ATTR, route);
        return exchange;
    }

    @Test
    void shouldReturnUnauthorizedWhenAuthorizationHeaderDoesNotUseBearer() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Basic dXNlcjpwYXNz");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldReturnUnauthorizedWhenTokenIsInvalid() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", "Bearer token");
        when(jwtUtil.validateToken("token")).thenReturn(null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldReturnUnauthorizedWhenSubjectIsNull() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", "Bearer token");
        stubToken("token", null, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldReturnUnauthorizedWhenSubjectIsBlank() {
        MockServerWebExchange exchange = exchange("/finances/expenses", "finances", "Bearer token");
        stubToken("token", "   ", List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowPublicLoginWhenServicePrefixIsStripped() {
        MockServerWebExchange exchange = exchange(
                "/users/auth/login", "users", null,
                "X-User-ID", "forged");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID")).isNull();
    }

    @Test
    void shouldAllowPingWithoutTokenAndStripIdentityHeaders() {
        MockServerWebExchange exchange = exchange(
                "/payments/ping", "payments", null,
                "X-Forwarded-For", "203.0.113.10, 10.0.0.1",
                "X-User-ID", "forged",
                "X-User-Roles", "ADMIN",
                "X-App-Scope", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isNull();
    }

    @Test
    void shouldAllowApiDocsWithoutToken() {
        MockServerWebExchange exchange = exchange("/users/v3/api-docs", "users", null);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void shouldAllowSwaggerUiWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/users/swagger-ui/index.html", "users", null);

        filter.filter(exchange, ex -> Mono.empty()).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void shouldAllowAdminServiceWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/admin/metrics", "admin", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-Roles")).isNull();
    }

    @Test
    void shouldRequireTokenForPublicSegmentOnNonBudgetsService() {
        MockServerWebExchange exchange = exchange(
                "/finances/public/abc-token", "finances", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowFitnessStravaCallbackViaDiscoveryPrefixWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/fitness/strava/callback?code=abc&state=xyz", "fitness", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN", "X-App-Scope", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isNull();
    }

    @Test
    void shouldAllowFitnessStravaCallbackViaHealthPrefixWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/health/strava/callback?code=abc&state=xyz", "fitness", null,
                "X-User-ID", "forged", "X-User-Roles", "ADMIN");
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isNull();
    }

    @Test
    void shouldRequireJwtForFitnessStravaStatus() {
        MockServerWebExchange exchange = exchange("/fitness/strava/status", "fitness", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldRequireJwtForFitnessStravaConnectSyncAndDisconnect() {
        for (String path : List.of(
                "/fitness/strava/connect",
                "/fitness/strava/sync",
                "/fitness/strava/disconnect",
                "/health/strava/status",
                "/health/strava/connect",
                "/health/strava/sync",
                "/health/strava/disconnect")) {
            MockServerWebExchange exchange = exchange(path, "fitness", null);
            AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

            filter.filter(exchange, ex -> {
                captured.set(ex);
                return Mono.empty();
            }).block();

            assertThat(exchange.getResponse().getStatusCode())
                    .as("path %s", path)
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(captured.get()).isNull();
        }
    }

    @Test
    void shouldRequireFitnessAudienceAndRoleForFitnessStravaRoutes() {
        MockServerWebExchange exchange = exchange("/fitness/strava/status", "fitness", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowFitnessStravaConnectWithFitnessToken() {
        MockServerWebExchange exchange = exchange(
                "/fitness/strava/connect", "fitness", "Bearer token",
                "X-User-ID", "forged");
        stubToken("token", USER_ID, List.of("HEALTH_USER"), List.of("FITNESS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-Roles"))
                .isEqualTo("HEALTH_USER");
    }

    @Test
    void shouldAllowFitnessUserWithMatchingAudienceAndRole() {
        MockServerWebExchange exchange = exchange(
                "/fitness/workouts", "fitness", "Bearer token",
                "X-App-Scope", "ADMIN", "X-User-ID", "forged");
        stubToken("token", USER_ID, List.of("HEALTH_USER"), List.of("FITNESS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isEqualTo(USER_ID);
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isEqualTo("HEALTH_USER");
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isNull();
    }

    @Test
    void shouldAllowAdminRoleForAnyAppScope() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-Roles"))
                .isEqualTo("ADMIN");
    }

    @Test
    void shouldForbidWhenAudienceIsNull() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowSharedTasksWithStudyScopeHeader() {
        MockServerWebExchange exchange = exchange("/tasks", "tasks", "Bearer token");
        stubToken("token", USER_ID, List.of("STUDY"), List.of("STUDY"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isEqualTo("STUDY");
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isEqualTo(USER_ID);
    }

    @Test
    void shouldAllowAssistantWithAdminRoleAndFinancesToken() {
        MockServerWebExchange exchange = exchange(
                "/assistant/chat", "assistant", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(forwarded.getHeaders().getFirst("X-App-Scope")).isEqualTo("FINANCES");
        assertThat(forwarded.getHeaders().getFirst("X-User-Roles")).isEqualTo("ADMIN");
    }

    @Test
    void shouldForbidAssistantWithoutAdminRole() {
        MockServerWebExchange exchange = exchange(
                "/assistant/chat", "assistant", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidAssistantWithAdminRoleButNonFinancesToken() {
        MockServerWebExchange exchange = exchange(
                "/assistant/chat", "assistant", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("ADMIN"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidAssistantWithNonFinancesToken() {
        MockServerWebExchange exchange = exchange(
                "/assistant/chat", "assistant", "Bearer token");
        stubToken("token", USER_ID, List.of("STUDY"), List.of("STUDY"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldForbidNotificationsAdminWithoutAdminRole() {
        MockServerWebExchange exchange = exchange(
                "/notifications/admin/logs", "notifications", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowNotificationsAdminWithAdminRole() {
        MockServerWebExchange exchange = exchange(
                "/notifications/admin/logs", "notifications", "Bearer token");
        stubToken("token", USER_ID, List.of("ADMIN"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
    }

    @Test
    void shouldDetectNotificationsRouteByRouteId() {
        MockServerWebExchange exchange = exchangeWithRouteId(
                "/reports/admin/logs", "reports", "notifications", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldAllowServiceRootPathWithValidToken() {
        MockServerWebExchange exchange = exchange("/finances", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
    }

    @Test
    void shouldHidePrefixedInternalPathWithoutToken() {
        MockServerWebExchange exchange = exchange(
                "/finances/internal/report", "finances", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldHideInternalRootPathWithoutToken() {
        MockServerWebExchange exchange = exchange("/internal", "users", null);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldReturnUnauthorizedWhenSessionWasRevoked() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        when(sessionValidator.validate(any(), anyInt()))
                .thenReturn(Mono.just(SessionValidationResult.REVOKED));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldReturnServiceUnavailableWhenSessionCheckIsUnavailable() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        when(sessionValidator.validate(any(), anyInt()))
                .thenReturn(Mono.just(SessionValidationResult.UNAVAILABLE));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(captured.get()).isNull();
    }

    @Test
    void shouldValidateTokenVersionFromClaim() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", USER_ID, List.of("FINANCES"), List.of("FINANCES"));
        lenient().when(jwt.getClaim("ver")).thenReturn(verClaim);
        when(verClaim.asInt()).thenReturn(3);
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get()).isNotNull();
        verify(sessionValidator).validate(UUID.fromString(USER_ID), 3);
    }

    @Test
    void shouldReturnUnauthorizedWhenSubjectIsNotUuid() {
        MockServerWebExchange exchange = exchange(
                "/finances/expenses", "finances", "Bearer token");
        stubToken("token", "not-a-uuid", List.of("FINANCES"), List.of("FINANCES"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(captured.get()).isNull();
        verify(sessionValidator, never()).validate(any(), anyInt());
    }

    @Test
    void shouldNotConsultSessionValidatorForUsersService() {
        MockServerWebExchange exchange = exchange(
                "/users/auth/me", "users", "Bearer token");
        stubToken("token", USER_ID, List.of("BUDGETS"), List.of("BUDGETS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        assertThat(exchange.getResponse().getStatusCode()).isNull();
        assertThat(captured.get().getRequest().getHeaders().getFirst("X-User-ID"))
                .isEqualTo(USER_ID);
        verify(sessionValidator, never()).validate(any(), anyInt());
    }
}
