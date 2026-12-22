package com.edu.silva.users.unit.security;

import com.auth0.jwt.interfaces.Claim;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserStatus;
import com.edu.silva.users.infra.security.SecurityFilter;
import com.edu.silva.users.infra.security.TokenService;
import com.edu.silva.users.repositories.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SecurityFilterTest {

    @Mock
    private TokenService tokenService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DecodedJWT decoded;
    @Mock
    private Claim purposeClaim;

    private SecurityFilter filter;

    @BeforeEach
    void setUp() {
        filter = new SecurityFilter(tokenService, userRepository);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest requestWithToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token");
        return request;
    }

    @Test
    void shouldRejectActionTokensAsSessionTokens() throws Exception {
        when(tokenService.verify("token")).thenReturn(decoded);
        when(decoded.getAudience()).thenReturn(List.of("FINANCES"));
        when(decoded.getClaim("purpose")).thenReturn(purposeClaim);
        when(purposeClaim.asString()).thenReturn(TokenService.PURPOSE_PASSWORD_RESET);

        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldIgnoreMalformedSubjectWithoutBlockingChain() throws Exception {
        when(tokenService.verify("token")).thenReturn(decoded);
        when(decoded.getAudience()).thenReturn(List.of("FINANCES"));
        when(decoded.getClaim("purpose")).thenReturn(purposeClaim);
        when(purposeClaim.asString()).thenReturn(null);
        when(decoded.getSubject()).thenReturn("not-a-uuid");

        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldContinueChainWhenUserWasDeleted() throws Exception {
        UUID userId = UUID.randomUUID();
        when(tokenService.verify("token")).thenReturn(decoded);
        when(decoded.getAudience()).thenReturn(List.of("FINANCES"));
        when(decoded.getClaim("purpose")).thenReturn(purposeClaim);
        when(purposeClaim.asString()).thenReturn(null);
        when(decoded.getSubject()).thenReturn(userId.toString());
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldAuthenticateValidSessionToken() throws Exception {
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setEmail("user@example.com");
        user.setUsername("user");
        user.setPassword("encoded");
        user.setStatus(UserStatus.OK);
        user.setTokenVersion(2);
        user.setRoles(List.of(com.edu.silva.users.domain.enums.UserRole.FINANCES));

        when(tokenService.verify("token")).thenReturn(decoded);
        when(decoded.getAudience()).thenReturn(List.of("FINANCES"));
        when(decoded.getClaim("purpose")).thenReturn(purposeClaim);
        when(purposeClaim.asString()).thenReturn(null);
        when(decoded.getSubject()).thenReturn(userId.toString());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(tokenService.tokenVersion(decoded)).thenReturn(2);

        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(requestWithToken(), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("user");
        assertThat(chain.getRequest()).isNotNull();
    }
}
