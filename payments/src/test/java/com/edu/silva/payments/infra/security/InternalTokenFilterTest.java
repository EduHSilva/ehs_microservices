package com.edu.silva.payments.infra.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class InternalTokenFilterTest {

    @Test
    void shouldRejectInternalPathWithoutToken() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("secret-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/payment-links");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Acesso interno não autorizado");
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldRejectInternalPathWithWrongToken() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("secret-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/payment-links");
        request.addHeader("X-Internal-Token", "wrong-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldFailClosedWhenConfiguredTokenIsBlank() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("  ");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/payment-links");
        request.addHeader("X-Internal-Token", "  ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void shouldAllowInternalPathWithValidToken() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("secret-token");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/payment-links");
        request.addHeader("X-Internal-Token", "secret-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldAllowPrefixedPaymentsInternalPathWithValidToken() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("secret-token");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/payments/internal/payment-links");
        request.addHeader("X-Internal-Token", "secret-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldNotInterceptWebhookOrPublicPaths() throws Exception {
        InternalTokenFilter filter = new InternalTokenFilter("");
        MockHttpServletRequest webhook = new MockHttpServletRequest("POST", "/webhooks/stripe");
        MockHttpServletResponse webhookResponse = new MockHttpServletResponse();
        FilterChain webhookChain = mock(FilterChain.class);

        filter.doFilter(webhook, webhookResponse, webhookChain);

        verify(webhookChain).doFilter(webhook, webhookResponse);

        MockHttpServletRequest ping = new MockHttpServletRequest("GET", "/");
        MockHttpServletResponse pingResponse = new MockHttpServletResponse();
        FilterChain pingChain = mock(FilterChain.class);

        filter.doFilter(ping, pingResponse, pingChain);

        verify(pingChain).doFilter(ping, pingResponse);
    }
}
