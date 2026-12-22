package com.edu.silva.budgets.infra.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class InternalTokenFilterTest {

    private final InternalTokenFilter filter =
            new InternalTokenFilter("secret-token", new com.fasterxml.jackson.databind.ObjectMapper());

    @Test
    void shouldRejectInternalPathWithoutToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/budgets/payment-status");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Acesso interno não autorizado");
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldRejectInternalPathWithWrongToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/budgets/payment-status");
        request.addHeader("X-Internal-Token", "wrong");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldRejectInternalPathWhenConfiguredTokenIsBlank() throws Exception {
        InternalTokenFilter blankFilter =
                new InternalTokenFilter("", new com.fasterxml.jackson.databind.ObjectMapper());
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/budgets/payment-status");
        request.addHeader("X-Internal-Token", "");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        blankFilter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldAllowInternalPathWithValidToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/internal/budgets/payment-status");
        request.addHeader("X-Internal-Token", "secret-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldAllowPrefixedBudgetsInternalPathWithValidToken() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST", "/budgets/internal/budgets/payment-status");
        request.addHeader("X-Internal-Token", "secret-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldBypassNonInternalPaths() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/budgets");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }
}
