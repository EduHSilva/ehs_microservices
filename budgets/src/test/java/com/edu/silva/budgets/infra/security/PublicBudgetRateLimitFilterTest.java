package com.edu.silva.budgets.infra.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PublicBudgetRateLimitFilterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicLong clock = new AtomicLong(1_000_000L);

    private PublicBudgetRateLimitFilter filter(int limit) {
        return new PublicBudgetRateLimitFilter(limit, objectMapper, clock::get);
    }

    private MockHttpServletRequest publicRequest(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET", "/budgets/public/" + java.util.UUID.randomUUID());
        request.addHeader("X-Forwarded-For", ip);
        return request;
    }

    @Test
    void shouldAllowUpToLimitAndRejectNextWithTooManyRequests() throws Exception {
        PublicBudgetRateLimitFilter filter = filter(2);

        MockHttpServletResponse first = new MockHttpServletResponse();
        MockHttpServletResponse second = new MockHttpServletResponse();
        MockHttpServletResponse third = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(publicRequest("203.0.113.10"), first, chain);
        filter.doFilter(publicRequest("203.0.113.10"), second, chain);
        filter.doFilter(publicRequest("203.0.113.10"), third, chain);

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(third.getHeader("Retry-After")).isEqualTo("60");
        assertThat(third.getContentAsString()).contains("Muitas requisições");
        verify(chain, org.mockito.Mockito.times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldIsolateLimitsByClientIp() throws Exception {
        PublicBudgetRateLimitFilter filter = filter(1);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletResponse first = new MockHttpServletResponse();
        MockHttpServletResponse second = new MockHttpServletResponse();

        filter.doFilter(publicRequest("203.0.113.10"), first, chain);
        filter.doFilter(publicRequest("203.0.113.11"), second, chain);

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(200);
        verify(chain, org.mockito.Mockito.times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldIgnoreNonPublicPaths() throws Exception {
        PublicBudgetRateLimitFilter filter = filter(1);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/budgets");
            request.addHeader("X-Forwarded-For", "203.0.113.10");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        verify(chain, org.mockito.Mockito.times(3)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldDisableLimitWhenConfiguredAsZero() throws Exception {
        PublicBudgetRateLimitFilter filter = filter(0);
        FilterChain chain = mock(FilterChain.class);

        for (int i = 0; i < 3; i++) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(publicRequest("203.0.113.10"), response, chain);
            assertThat(response.getStatus()).isEqualTo(200);
        }

        verify(chain, org.mockito.Mockito.times(3)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldResetCounterInNextMinuteWindow() throws Exception {
        PublicBudgetRateLimitFilter filter = filter(1);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletResponse first = new MockHttpServletResponse();
        filter.doFilter(publicRequest("203.0.113.10"), first, chain);
        assertThat(first.getStatus()).isEqualTo(200);

        MockHttpServletResponse blocked = new MockHttpServletResponse();
        filter.doFilter(publicRequest("203.0.113.10"), blocked, chain);
        assertThat(blocked.getStatus()).isEqualTo(429);

        clock.addAndGet(60_000L);

        MockHttpServletResponse nextWindow = new MockHttpServletResponse();
        filter.doFilter(publicRequest("203.0.113.10"), nextWindow, chain);
        assertThat(nextWindow.getStatus()).isEqualTo(200);
        verify(chain, org.mockito.Mockito.times(2)).doFilter(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }
}
