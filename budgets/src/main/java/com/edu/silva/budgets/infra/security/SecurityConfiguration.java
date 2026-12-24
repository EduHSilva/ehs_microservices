package com.edu.silva.budgets.infra.security;

import com.edu.silva.common.DefaultResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfiguration {

    private static final String[] PUBLIC_ENDPOINTS = {
            "/ping",
            // Link de aprovação enviado ao cliente: autenticação é o token da URL.
            "/budgets/public/**",
            // Serviço-a-serviço: o InternalTokenFilter valida X-Internal-Token.
            "/internal/**",
            "/actuator/**",
            "/v3/api-docs/**",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/error"
    };

    private final GatewayAuthenticationFilter gatewayAuthenticationFilter;
    private final InternalTokenFilter internalTokenFilter;
    private final PublicBudgetRateLimitFilter publicBudgetRateLimitFilter;
    private final ObjectMapper objectMapper;

    public SecurityConfiguration(
            GatewayAuthenticationFilter gatewayAuthenticationFilter,
            InternalTokenFilter internalTokenFilter,
            PublicBudgetRateLimitFilter publicBudgetRateLimitFilter,
            ObjectMapper objectMapper
    ) {
        this.gatewayAuthenticationFilter = gatewayAuthenticationFilter;
        this.internalTokenFilter = internalTokenFilter;
        this.publicBudgetRateLimitFilter = publicBudgetRateLimitFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(PUBLIC_ENDPOINTS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authException) ->
                                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Não autenticado")))
                .addFilterBefore(publicBudgetRateLimitFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(internalTokenFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(gatewayAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(new DefaultResponse<Void>(message)));
    }
}
