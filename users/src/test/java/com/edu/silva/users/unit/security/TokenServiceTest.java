package com.edu.silva.users.unit.security;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.edu.silva.common.enums.AppScope;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.enums.UserRole;
import com.edu.silva.users.infra.security.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TokenServiceTest {

    private TokenService tokenService;
    private User user;

    @BeforeEach
    void setUp() {
        tokenService = new TokenService();
        ReflectionTestUtils.setField(tokenService, "secret", "test-secret-key-for-jwt");
        ReflectionTestUtils.setField(tokenService, "sessionTtlHours", 2L);
        user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("edu");
        user.setEmail("edu@example.com");
        user.setRoles(List.of(UserRole.STUDY, UserRole.FINANCES));
        user.setTokenVersion(3);
    }

    @Test
    void shouldGenerateAndVerifySessionToken() {
        String token = tokenService.generateToken(user, AppScope.STUDY);

        DecodedJWT jwt = tokenService.verify(token);
        assertThat(jwt).isNotNull();
        assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
        assertThat(jwt.getAudience()).containsExactly("STUDY");
        assertThat(jwt.getClaim("roles").asList(String.class)).containsExactlyInAnyOrder("STUDY", "FINANCES");
        assertThat(tokenService.tokenVersion(jwt)).isEqualTo(3);
        assertThat(tokenService.validateToken(token)).isEqualTo(user.getId().toString());
    }

    @Test
    void shouldReturnNullOrEmptyForInvalidToken() {
        assertThat(tokenService.verify("garbage")).isNull();
        assertThat(tokenService.validateToken("garbage")).isEmpty();
        assertThat(tokenService.verifyActionToken("garbage", TokenService.PURPOSE_APP_ACCESS)).isNull();
    }

    @Test
    void shouldRejectTokenSignedWithAnotherSecret() {
        TokenService other = new TokenService();
        ReflectionTestUtils.setField(other, "secret", "another-secret-key");
        ReflectionTestUtils.setField(other, "sessionTtlHours", 2L);

        String token = other.generateToken(user, AppScope.STUDY);

        assertThat(tokenService.verify(token)).isNull();
    }

    @Test
    void shouldGenerateActionTokensWithPurposeAndClaims() {
        String appToken = tokenService.generateAppAccessToken(user, AppScope.BUDGETS, "BUDGETS");
        String resetToken = tokenService.generatePasswordResetToken(user);

        DecodedJWT appJwt = tokenService.verifyActionToken(appToken, TokenService.PURPOSE_APP_ACCESS);
        assertThat(appJwt).isNotNull();
        assertThat(appJwt.getClaim("app").asString()).isEqualTo("BUDGETS");
        assertThat(appJwt.getClaim("role").asString()).isEqualTo("BUDGETS");
        assertThat(appJwt.getClaim("ver").asInt()).isEqualTo(3);
        assertThat(appJwt.getAudience()).isNullOrEmpty();

        DecodedJWT resetJwt = tokenService.verifyActionToken(resetToken, TokenService.PURPOSE_PASSWORD_RESET);
        assertThat(resetJwt).isNotNull();
        assertThat(tokenService.verifyActionToken(resetToken, TokenService.PURPOSE_APP_ACCESS)).isNull();
        assertThat(tokenService.verifyActionToken(appToken, TokenService.PURPOSE_PASSWORD_RESET)).isNull();
    }
}
