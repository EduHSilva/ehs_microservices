package com.edu.silva.budgets.infra.security;

import com.edu.silva.common.DefaultResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Limita as requisições às rotas públicas de aprovação por IP (janela fixa
 * de 1 minuto). Valor <= 0 desliga o limite.
 */
@Component
public class PublicBudgetRateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final int MAX_BUCKETS = 10_000;

    private final int limitPerMinute;
    private final ObjectMapper objectMapper;
    private final LongSupplier clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Autowired
    public PublicBudgetRateLimitFilter(
            @Value("${budgets.public-rate-limit-per-minute:60}") int limitPerMinute,
            ObjectMapper objectMapper
    ) {
        this(limitPerMinute, objectMapper, System::currentTimeMillis);
    }

    PublicBudgetRateLimitFilter(int limitPerMinute, ObjectMapper objectMapper, LongSupplier clock) {
        this.limitPerMinute = limitPerMinute;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        if (limitPerMinute <= 0 || !isPublicBudgetPath(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!allow(clientIp(request))) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(objectMapper.writeValueAsString(
                    new DefaultResponse<Void>("Muitas requisições. Tente novamente em instantes.")));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean allow(String key) {
        long now = clock.getAsLong();
        long windowStart = now - (now % WINDOW_MILLIS);
        if (buckets.size() >= MAX_BUCKETS) {
            buckets.entrySet().removeIf(entry -> entry.getValue().windowStart() != windowStart);
            if (buckets.size() >= MAX_BUCKETS) {
                buckets.clear();
            }
        }
        Bucket bucket = buckets.compute(key, (k, current) -> {
            if (current == null || current.windowStart() != windowStart) {
                return new Bucket(windowStart, 1);
            }
            return new Bucket(windowStart, current.count() + 1);
        });
        return bucket.count() <= limitPerMinute;
    }

    private boolean isPublicBudgetPath(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path == null) {
            return false;
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        return path.equals("/budgets/public") || path.startsWith("/budgets/public/");
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    private record Bucket(long windowStart, int count) {
    }
}
