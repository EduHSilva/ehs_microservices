package com.edu.silva.gateway;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtUtilTest {

    private static final String SECRET = "test-secret-key-for-jwt";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil(SECRET);
    }

    private String token(String issuer, String secret, Instant expiresAt) {
        var builder = JWT.create()
                .withSubject("user-id")
                .withAudience("FINANCES")
                .withClaim("roles", List.of("FINANCES"));
        if (issuer != null) {
            builder.withIssuer(issuer);
        }
        if (expiresAt != null) {
            builder.withExpiresAt(expiresAt);
        }
        return builder.sign(Algorithm.HMAC256(secret));
    }

    private String token(String issuer, String secret) {
        return token(issuer, secret, Instant.now().plusSeconds(60));
    }

    @Test
    void shouldValidateTokenIssuedByAuthWithCorrectSecret() {
        String token = token("auth", SECRET);

        DecodedJWT jwt = jwtUtil.validateToken(token);

        assertThat(jwt).isNotNull();
        assertThat(jwt.getIssuer()).isEqualTo("auth");
        assertThat(jwt.getSubject()).isEqualTo("user-id");
        assertThat(jwt.getAudience()).containsExactly("FINANCES");
        assertThat(jwt.getClaim("roles").asList(String.class)).containsExactly("FINANCES");
    }

    @Test
    void shouldRejectTokenWithWrongIssuer() {
        assertThat(jwtUtil.validateToken(token("users", SECRET))).isNull();
    }

    @Test
    void shouldRejectTokenWithoutIssuer() {
        assertThat(jwtUtil.validateToken(token(null, SECRET))).isNull();
    }

    @Test
    void shouldRejectTokenSignedWithDifferentSecret() {
        assertThat(jwtUtil.validateToken(token("auth", "another-secret-key"))).isNull();
    }

    @Test
    void shouldRejectTokenWithTamperedSignature() {
        String valid = token("auth", SECRET);
        int signatureStart = valid.lastIndexOf('.') + 1;
        int tamperIndex = signatureStart + 10;
        char replacement = valid.charAt(tamperIndex) == 'A' ? 'B' : 'A';
        String tampered = valid.substring(0, tamperIndex) + replacement
                + valid.substring(tamperIndex + 1);

        assertThat(jwtUtil.validateToken(tampered)).isNull();
    }

    @Test
    void shouldRejectMalformedToken() {
        assertThat(jwtUtil.validateToken("not-a-jwt")).isNull();
        assertThat(jwtUtil.validateToken("")).isNull();
    }

    @Test
    void shouldRejectExpiredToken() {
        String expired = token("auth", SECRET, Instant.now().minusSeconds(60));

        assertThat(jwtUtil.validateToken(expired)).isNull();
    }
}
