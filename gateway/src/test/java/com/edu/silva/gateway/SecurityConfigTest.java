package com.edu.silva.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityConfigTest {

    @Test
    void shouldEnableWebFluxSecurity() {
        assertThat(SecurityConfig.class.getAnnotation(EnableWebFluxSecurity.class)).isNotNull();
    }

    @Test
    void shouldExposeSecurityWebFilterChainBean() throws Exception {
        SecurityConfig config = new SecurityConfig();
        Method method = SecurityConfig.class.getMethod("securityWebFilterChain", ServerHttpSecurity.class);

        assertThat(method.getReturnType()).isEqualTo(SecurityWebFilterChain.class);
        assertThat(method.isAnnotationPresent(org.springframework.context.annotation.Bean.class)).isTrue();
        assertThat(config).isNotNull();
    }
}
