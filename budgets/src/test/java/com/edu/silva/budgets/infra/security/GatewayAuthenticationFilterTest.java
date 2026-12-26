package com.edu.silva.budgets.infra.security;

import com.edu.silva.budgets.infra.config.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayAuthenticationFilterTest {

    private GatewayAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        filter = new GatewayAuthenticationFilter();
        SecurityContextHolder.clearContext();
        UserContext.clear();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        UserContext.clear();
    }

    @Test
    void shouldAuthenticateUserFromGatewayHeaders() throws Exception {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-ID", userId.toString());
        request.addHeader("X-User-Roles", "BUDGETS, ADMIN , ");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<UUID> userDuringChain = new AtomicReference<>();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> {
            chainCalled.set(true);
            userDuringChain.set(UserContext.getUser());
        });

        assertThat(chainCalled).isTrue();
        assertThat(userDuringChain.get()).isEqualTo(userId);
        assertThat(UserContext.getUser()).isNull();

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal()).isEqualTo(userId);
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_BUDGETS", "ROLE_ADMIN");
    }

    @Test
    void shouldAuthenticateWithoutRoles() throws Exception {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-ID", userId.toString());
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getAuthorities()).isEmpty();
    }

    @Test
    void shouldTreatBlankRolesHeaderAsNoRoles() throws Exception {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-ID", userId.toString());
        request.addHeader("X-User-Roles", "   ");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getAuthorities()).isEmpty();
    }

    @Test
    void shouldContinueChainWithoutAuthenticationWhenUserHeaderIsMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isTrue();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(UserContext.getUser()).isNull();
    }

    @Test
    void shouldRejectInvalidUserHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-ID", "not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chainCalled.set(true));

        assertThat(chainCalled).isFalse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid X-User-ID");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(UserContext.getUser()).isNull();
    }

    @Test
    void shouldExposeRolesInUserContextDuringRequest() throws Exception {
        UUID userId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-ID", userId.toString());
        request.addHeader("X-User-Roles", "budgets, admin");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean adminDuringChain = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) ->
                adminDuringChain.set(UserContext.isAdmin()));

        assertThat(adminDuringChain.get()).isTrue();
        assertThat(UserContext.getRoles()).isEmpty();
    }

}
