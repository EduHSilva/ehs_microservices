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
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

@ExtendWith(MockitoExtension.class)
class JwtAuthFilterTest {

    @Mock
    private JwtUtil jwtUtil;
    @Mock
    private DecodedJWT jwt;
    @Mock
    private Claim rolesClaim;

    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtAuthFilter(jwtUtil);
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
        stubToken("token", "user-id", List.of("FINANCES"), List.of("STUDY"));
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
        stubToken("token", "user-id", List.of("STUDY"), List.of("FINANCES"));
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
                "/budgets/public/abc-token", "budgets", null,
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
        stubToken("token", "user-id", List.of("FINANCES"), List.of("FINANCES"));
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
        stubToken("token", "user-id", List.of("BUDGETS"), List.of("BUDGETS"));
        AtomicReference<ServerWebExchange> captured = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            captured.set(ex);
            return Mono.empty();
        }).block();

        ServerHttpRequest forwarded = captured.get().getRequest();
        assertThat(forwarded.getHeaders().getFirst("X-User-ID")).isEqualTo("user-id");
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
}
