package com.edu.silva.gateway;

import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.edu.silva.common.Logger;
import com.edu.silva.common.enums.AppScope;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

@Component
public class JwtAuthFilter implements GlobalFilter, Ordered {

    private static final java.util.Set<String> PUBLIC_AUTH_PATHS = java.util.Set.of(
            "/auth/login",
            "/auth/register",
            "/auth/apps/request",
            "/auth/apps/confirm",
            "/auth/password/forgot",
            "/auth/password/reset"
    );

    private static final org.slf4j.Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);
    private final JwtUtil jwtUtil;
    private final SessionValidator sessionValidator;

    public JwtAuthFilter(JwtUtil jwtUtil, SessionValidator sessionValidator) {
        this.jwtUtil = jwtUtil;
        this.sessionValidator = sessionValidator;
    }

    @Override
    public int getOrder() {
        // Precisa rodar antes do RewritePath das rotas/serviços para validar o
        // caminho completo (com prefixo do serviço).
        return -100;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String rawPath = exchange.getRequest().getURI().getPath();
        String method = exchange.getRequest().getMethod().name();
        Map<String, Object> meta = null;
        String ip = getClientIp(exchange);

        Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
        String service = route != null ? route.getUri().getHost() : null;

        String path = stripServicePrefix(rawPath, service);

        // Rotas internas entre serviços nunca são expostas pelo gateway.
        if (isInternalPath(rawPath) || isInternalPath(path)) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }

        // Rotas públicas: saúde, endpoints públicos de autenticação, confirmação de
        // cadastro, aprovação pública de orçamento e documentação. O Spring Boot Admin
        // não usa JWT: o próprio admin exige login por sessão. Headers de identidade
        // enviados pelo cliente são removidos.
        if (isPublicPath(path, service)) {
            Logger.log(null, method, path, service, meta, ip);
            return chain.filter(stripClientIdentity(exchange));
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        String token = authHeader.substring(7);

        DecodedJWT jwt = jwtUtil.validateToken(token);
        if (jwt == null) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }
        List<String> roles = jwt.getClaim("roles").asList(String.class);

        boolean notificationsRoute = "notifications".equalsIgnoreCase(service)
                || (route != null && "notifications".equalsIgnoreCase(route.getId()));
        if (notificationsRoute && (path.startsWith("/admin") || path.startsWith("/notifications/admin"))
                && (roles == null || !roles.contains("ADMIN"))) {
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }
        // O payments não tem AppScope; rotas administrativas de assinaturas exigem ADMIN.
        boolean paymentsRoute = "payments".equalsIgnoreCase(service)
                || (route != null && "payments".equalsIgnoreCase(route.getId()));
        if (paymentsRoute && (path.startsWith("/admin") || path.startsWith("/payments/admin"))
                && (roles == null || !roles.contains("ADMIN"))) {
            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
            return exchange.getResponse().setComplete();
        }

        Optional<AppScope> appScope = AppScope.fromService(service);
        // `tasks` é compartilhado pelo StudyFlow e pelo Orçamentos (lembretes). Sem app
        // próprio, o `aud` do token decide qual escopo a requisição assume; o header
        // X-App-Scope leva essa decisão ao serviço, que só devolve as tarefas da origem.
        String taskScope = null;
        if (appScope.isEmpty() && "tasks".equalsIgnoreCase(service)) {
            taskScope = resolveSharedScope(jwt.getAudience(), roles);
            if (taskScope == null) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                return exchange.getResponse().setComplete();
            }
        }
        if (appScope.isPresent()) {
            AppScope app = appScope.get();
            List<String> audience = jwt.getAudience();
            boolean audienceMatches = audience != null && audience.stream()
                    .anyMatch(aud -> app.name().equalsIgnoreCase(aud));

            // O token precisa ter sido emitido para esta aplicação (aud) e o
            // usuário precisa ter a role exigida por ela.
            if (!audienceMatches || !app.allows(roles)) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                return exchange.getResponse().setComplete();
            }
        }

        // O assistente não é uma aplicação: por enquanto só atende tokens do
        // Finanças de usuários ADMIN e recebe o escopo explícito para recusar
        // qualquer outro uso.
        String assistantScope = null;
        if (appScope.isEmpty() && "assistant".equalsIgnoreCase(service)) {
            assistantScope = resolveAssistantScope(jwt.getAudience(), roles);
            if (assistantScope == null) {
                exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                return exchange.getResponse().setComplete();
            }
        }

        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }
        String rolesHeader = roles == null ? "" : String.join(",", roles);
        String appScopeHeader = taskScope != null ? taskScope : assistantScope;
        String finalAppScopeHeader = appScopeHeader;

        // O próprio users valida status/tokenVersion na sua SecurityFilter.
        if ("users".equalsIgnoreCase(service)) {
            return forward(exchange, chain, subject, rolesHeader, finalAppScopeHeader,
                    method, path, service, meta, ip);
        }

        UUID userId;
        try {
            userId = UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        }

        int ver = tokenVersion(jwt);
        return sessionValidator.validate(userId, ver).flatMap(result -> switch (result) {
            case VALID -> forward(exchange, chain, subject, rolesHeader, finalAppScopeHeader,
                    method, path, service, meta, ip);
            case REVOKED -> {
                exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                yield exchange.getResponse().setComplete();
            }
            case UNAVAILABLE -> {
                exchange.getResponse().setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
                yield exchange.getResponse().setComplete();
            }
        });
    }

    private Mono<Void> forward(
            ServerWebExchange exchange,
            GatewayFilterChain chain,
            String subject,
            String rolesHeader,
            String appScopeHeader,
            String method,
            String path,
            String service,
            Map<String, Object> meta,
            String ip
    ) {
        ServerWebExchange mutated = exchange.mutate()
                .request(builder ->
                        builder.headers(headers -> {
                            headers.set("X-User-ID", subject);
                            headers.set("X-User-Roles", rolesHeader);
                            headers.remove("X-App-Scope");
                            if (appScopeHeader != null) {
                                headers.set("X-App-Scope", appScopeHeader);
                            }
                        }))
                .build();

        Logger.log(subject, method, path, service, meta, ip);
        return chain.filter(mutated);
    }

    private int tokenVersion(DecodedJWT jwt) {
        Claim claim = jwt.getClaim("ver");
        Integer version = claim == null ? null : claim.asInt();
        return version == null ? 0 : version;
    }

    private ServerWebExchange stripClientIdentity(ServerWebExchange exchange) {
        return exchange.mutate()
                .request(builder -> builder.headers(headers -> {
                    headers.remove("X-User-ID");
                    headers.remove("X-User-Roles");
                    headers.remove("X-App-Scope");
                }))
                .build();
    }

    private String stripServicePrefix(String rawPath, String service) {
        if (rawPath == null) {
            return "/";
        }
        if (service == null || service.isBlank()) {
            return rawPath;
        }
        String prefix = "/" + service.toLowerCase();
        String lower = rawPath.toLowerCase();
        if (lower.equals(prefix)) {
            return "/";
        }
        if (lower.startsWith(prefix + "/")) {
            return rawPath.substring(prefix.length());
        }
        return rawPath;
    }

    private boolean isInternalPath(String path) {
        return path != null && (path.equals("/internal") || path.startsWith("/internal/") || path.contains("/internal/"));
    }

    private boolean isPublicPath(String path, String service) {
        if (path == null) {
            return false;
        }
        if (path.equals("/ping") || path.startsWith("/ping/")) {
            return true;
        }
        if (PUBLIC_AUTH_PATHS.contains(path)) {
            return true;
        }
        if (path.equals("/confirm") || path.startsWith("/confirm/")) {
            return true;
        }
        if ("budgets".equalsIgnoreCase(service)
                && (path.equals("/budgets/public") || path.startsWith("/budgets/public/"))) {
            return true;
        }
        // Webhook do Stripe: chamado pelo provedor sem JWT, somente no serviço payments.
        if ("payments".equalsIgnoreCase(service)
                && (path.equals("/webhooks/stripe")
                || path.equals("/payments/webhooks/stripe")
                || path.equals("/webhooks/stripe/connect")
                || path.equals("/payments/webhooks/stripe/connect"))) {
            return true;
        }
        // Callback OAuth do Strava no fitness: o Strava redireciona o navegador
        // sem JWT. Vale para o discovery locator (/fitness/strava/callback) e
        // para a rota explícita (/health/strava/callback).
        if ("fitness".equalsIgnoreCase(service)
                && (path.equals("/strava/callback") || path.equals("/health/strava/callback"))) {
            return true;
        }
        if ("admin".equalsIgnoreCase(service)) {
            return true;
        }
        return path.contains("swagger") || path.startsWith("/v3/api-docs");
    }

    /**
     * Escopo de uma requisição ao serviço compartilhado `tasks`: vale a aplicação que
     * emitiu o token (aud) e cuja role o usuário possui. Tokens de outras aplicações
     * continuam sem acesso.
     */
    private String resolveSharedScope(List<String> audience, List<String> roles) {
        for (AppScope app : List.of(AppScope.BUDGETS, AppScope.STUDY)) {
            boolean audienceMatches = audience != null && audience.stream()
                    .anyMatch(aud -> app.name().equalsIgnoreCase(aud));
            if (audienceMatches && app.allows(roles)) {
                return app.name();
            }
        }
        return null;
    }

    /**
     * Escopo do assistente: somente tokens emitidos para o Finanças (aud) de
     * usuários com a role ADMIN. O serviço recebe {@code X-App-Scope=FINANCES}
     * e {@code X-User-Roles}, recusando qualquer outro uso.
     */
    private String resolveAssistantScope(List<String> audience, List<String> roles) {
        AppScope finances = AppScope.FINANCES;
        boolean audienceMatches = audience != null && audience.stream()
                .anyMatch(aud -> finances.name().equalsIgnoreCase(aud));
        boolean isAdmin = roles != null && roles.contains(AppScope.ADMIN_ROLE);
        return audienceMatches && isAdmin ? finances.name() : null;
    }

    private String getClientIp(ServerWebExchange exchange) {
        try {
            String xForwardedFor = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");

            if (xForwardedFor != null && !xForwardedFor.isBlank()) {
                return xForwardedFor.split(",")[0].trim();
            }

            if (exchange.getRequest().getRemoteAddress() != null) {
                return exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
            }
        } catch (Exception e) {
            //
        }
        return null;
    }
}
