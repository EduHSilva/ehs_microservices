package com.edu.silva.payments.infra.security;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentsAuthFilterTest {

    private final PaymentsAuthFilter filter = new PaymentsAuthFilter();
    private final UUID userId = UUID.randomUUID();

    private void assertBlocked(String method, String path, String userIdHeader, String rolesHeader,
                               int expectedStatus) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (userIdHeader != null) {
            request.addHeader(RequestIdentity.USER_ID_HEADER, userIdHeader);
        }
        if (rolesHeader != null) {
            request.addHeader(RequestIdentity.USER_ROLES_HEADER, rolesHeader);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(chain.getRequest()).isNull();
    }

    private void assertPasses(String method, String path, String userIdHeader, String rolesHeader)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRequestURI(path);
        if (userIdHeader != null) {
            request.addHeader(RequestIdentity.USER_ID_HEADER, userIdHeader);
        }
        if (rolesHeader != null) {
            request.addHeader(RequestIdentity.USER_ROLES_HEADER, rolesHeader);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldAllowPublicWebhookAndInternalPaths() throws Exception {
        assertPasses("POST", "/webhooks/stripe", null, null);
        assertPasses("POST", "/payments/webhooks/stripe", null, null);
        assertPasses("POST", "/webhooks/stripe/connect", null, null);
        assertPasses("POST", "/payments/webhooks/stripe/connect", null, null);
        assertPasses("GET", "/internal/entitlements", null, null);
        assertPasses("GET", "/ping", null, null);
    }

    @Test
    void shouldRequireValidUserIdOnUserRoutes() throws Exception {
        assertBlocked("GET", "/plans", null, null, 401);
        assertBlocked("GET", "/plans", "invalid", null, 401);
        assertBlocked("GET", "/payments/plans", null, null, 401);
        assertBlocked("GET", "/subscriptions/me", null, null, 401);
        assertBlocked("POST", "/subscriptions/checkout", null, null, 401);
        assertBlocked("POST", "/subscriptions/portal", "bad", null, 401);
        assertBlocked("GET", "/connect/account", null, null, 401);
        assertBlocked("POST", "/connect/onboarding", "invalid", null, 401);
        assertBlocked("POST", "/payments/connect/dashboard", null, null, 401);

        assertPasses("GET", "/plans", userId.toString(), null);
        assertPasses("GET", "/subscriptions/me", userId.toString(), "USER");
        assertPasses("POST", "/subscriptions/checkout", userId.toString(), null);
        assertPasses("POST", "/subscriptions/portal", userId.toString(), null);
        assertPasses("GET", "/connect/account", userId.toString(), null);
        assertPasses("POST", "/connect/onboarding", userId.toString(), "USER");
        assertPasses("POST", "/payments/connect/dashboard", userId.toString(), null);
    }

    @Test
    void shouldRequireAdminRoleOnAdminRoutes() throws Exception {
        assertBlocked("GET", "/admin/subscriptions", userId.toString(), null, 403);
        assertBlocked("GET", "/admin/subscriptions", userId.toString(), "USER", 403);
        assertBlocked("POST", "/admin/subscriptions/x/resync", userId.toString(), "USER", 403);
        assertBlocked("GET", "/admin/subscriptions", null, "ADMIN", 401);
        assertBlocked("GET", "/payments/admin/subscriptions", userId.toString(), "USER", 403);

        assertPasses("GET", "/admin/subscriptions", userId.toString(), "ADMIN");
        assertPasses("GET", "/admin/subscriptions", userId.toString(), "USER,ADMIN");
        assertPasses("POST", "/admin/subscriptions/x/cancel", userId.toString(), "admin");
        assertPasses("GET", "/payments/admin/subscriptions", userId.toString(), "ADMIN");
    }

    @Test
    void shouldWriteJsonErrorBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/subscriptions");
        request.addHeader(RequestIdentity.USER_ID_HEADER, userId.toString());
        request.addHeader(RequestIdentity.USER_ROLES_HEADER, "USER");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString())
                .contains("\"message\":\"Acesso restrito a administradores\"");
    }
}
