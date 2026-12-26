package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.ConnectAccountResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.PaymentsAuthFilter;
import com.edu.silva.payments.infra.security.RequestIdentity;
import com.edu.silva.payments.services.ConnectService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConnectControllerTest {

    private ConnectService connectService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        connectService = mock(ConnectService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ConnectController(connectService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new PaymentsAuthFilter())
                .build();
    }

    private String userId() {
        return UUID.randomUUID().toString();
    }

    private ConnectAccountResponse accountStatus(boolean ready) {
        return new ConnectAccountResponse(
                ready, ready, ready, ready, ready,
                ready ? List.of() : List.of("external_account"),
                ready ? null : "requirements.past_due",
                "BR", new BigDecimal("3.99"), 39L);
    }

    @Test
    void shouldReturnAccountStatusForAuthenticatedUser() throws Exception {
        String userId = userId();
        when(connectService.getStatus(UUID.fromString(userId))).thenReturn(accountStatus(false));

        mockMvc.perform(get("/connect/account")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountExists").value(false))
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.requirementsDue[0]").value("external_account"))
                .andExpect(jsonPath("$.disabledReason").value("requirements.past_due"))
                .andExpect(jsonPath("$.country").value("BR"))
                .andExpect(jsonPath("$.cardFeePercent").value(3.99))
                .andExpect(jsonPath("$.cardFeeFixedCents").value(39));

        verify(connectService).getStatus(UUID.fromString(userId));
    }

    @Test
    void shouldStartOnboardingAndReturnUrl() throws Exception {
        String userId = userId();
        when(connectService.startOnboarding(UUID.fromString(userId)))
                .thenReturn("https://connect.stripe.com/setup/abc");

        mockMvc.perform(post("/connect/onboarding")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://connect.stripe.com/setup/abc"));

        verify(connectService).startOnboarding(UUID.fromString(userId));
    }

    @Test
    void shouldStartDashboardAndReturnUrl() throws Exception {
        String userId = userId();
        when(connectService.startDashboard(UUID.fromString(userId)))
                .thenReturn("https://connect.stripe.com/express/abc");

        mockMvc.perform(post("/connect/dashboard")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://connect.stripe.com/express/abc"));

        verify(connectService).startDashboard(UUID.fromString(userId));
    }

    @Test
    void shouldRequireUserIdOnAllConnectRoutes() throws Exception {
        mockMvc.perform(get("/connect/account"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Não autenticado"));
        mockMvc.perform(post("/connect/onboarding"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/connect/dashboard"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(connectService);
    }

    @Test
    void shouldMapServiceErrorsFromConnectRoutes() throws Exception {
        String userId = userId();
        when(connectService.startDashboard(UUID.fromString(userId)))
                .thenThrow(new PaymentExceptions.NotFoundException("Conta de recebimento ainda não cadastrada"));
        when(connectService.startOnboarding(UUID.fromString(userId)))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));
        when(connectService.getStatus(UUID.fromString(userId)))
                .thenThrow(new PaymentExceptions.PaymentGatewayException("Falha ao consultar conta"));

        mockMvc.perform(post("/connect/dashboard")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/connect/onboarding")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/connect/account")
                        .header(RequestIdentity.USER_ID_HEADER, userId))
                .andExpect(status().isBadGateway());
    }
}
