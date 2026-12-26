package com.edu.silva.payments.infra.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Segunda camada de autenticação do serviço (o gateway já valida o JWT e injeta
 * {@code X-User-ID}/{@code X-User-Roles}). Rotas de usuário exigem UUID válido;
 * rotas {@code /admin/**} exigem também a role {@code ADMIN}. Webhook e rotas
 * internas ficam fora deste filtro (interno é protegido por
 * {@link InternalTokenFilter}).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class PaymentsAuthFilter extends OncePerRequestFilter {

    private static final String UNAUTHORIZED_BODY =
            "{\"message\":\"" + RequestIdentity.UNAUTHORIZED_MESSAGE + "\"}";
    private static final String FORBIDDEN_BODY =
            "{\"message\":\"" + RequestIdentity.FORBIDDEN_MESSAGE + "\"}";

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        String path = normalizePath(request.getRequestURI());
        boolean adminPath = path.equals("/admin") || path.startsWith("/admin/");
        boolean userPath = path.equals("/plans") || path.startsWith("/plans/")
                || path.equals("/subscriptions") || path.startsWith("/subscriptions/")
                || path.equals("/connect") || path.startsWith("/connect/");
        if (!adminPath && !userPath) {
            filterChain.doFilter(request, response);
            return;
        }

        if (RequestIdentity.parseUuid(request.getHeader(RequestIdentity.USER_ID_HEADER)) == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, UNAUTHORIZED_BODY);
            return;
        }
        if (adminPath && !RequestIdentity.hasAdminRole(request)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, FORBIDDEN_BODY);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private String normalizePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "";
        }
        if (rawPath.equals("/payments")) {
            return "";
        }
        if (rawPath.startsWith("/payments/")) {
            return rawPath.substring("/payments".length());
        }
        return rawPath;
    }

    private void writeError(HttpServletResponse response, int status, String body) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(body);
    }
}
