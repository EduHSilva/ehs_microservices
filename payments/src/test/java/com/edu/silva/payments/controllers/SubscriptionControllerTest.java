package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CheckoutRequest;
import com.edu.silva.payments.domain.dtos.CheckoutSessionResponse;
import com.edu.silva.payments.domain.dtos.PlanPriceResponse;
import com.edu.silva.payments.domain.dtos.PlanResponse;
import com.edu.silva.payments.domain.dtos.PortalSessionResponse;
import com.edu.silva.payments.domain.dtos.SubscriptionMeResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.PaymentsAuthFilter;
import com.edu.silva.payments.services.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SubscriptionControllerTest {

    private SubscriptionService subscriptionService;
    private MockMvc mockMvc;
    private UUID userId;

    @BeforeEach
    void setUp() {
        subscriptionService = mock(SubscriptionService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new SubscriptionController(subscriptionService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new PaymentsAuthFilter())
                .build();
        userId = UUID.randomUUID();
    }

    @Test
    void shouldRejectRequestsWithoutUserIdHeader() throws Exception {
        mockMvc.perform(get("/plans"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Não autenticado"));

        mockMvc.perform(get("/subscriptions/me").header("X-User-ID", "not-a-uuid"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(subscriptionService);
    }

    @Test
    void shouldListPlansForAuthenticatedUser() throws Exception {
        PlanResponse plan = new PlanResponse("FINANCES", "Finanças", "desc", 3,
                List.of("FINANCES"), Map.of("MONTHLY", new PlanPriceResponse(2000L, "BRL")));
        when(subscriptionService.listPlans()).thenReturn(List.of(plan));

        mockMvc.perform(get("/plans").header("X-User-ID", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FINANCES"))
                .andExpect(jsonPath("$[0].trialDays").value(3))
                .andExpect(jsonPath("$[0].entitledApps[0]").value("FINANCES"))
                .andExpect(jsonPath("$[0].prices.MONTHLY.priceCents").value(2000))
                .andExpect(jsonPath("$[0].prices.MONTHLY.currency").value("BRL"));
    }

    @Test
    void shouldCreateCheckoutUsingHeaderUserId() throws Exception {
        when(subscriptionService.createCheckout(eq(userId), any(CheckoutRequest.class)))
                .thenReturn(new CheckoutSessionResponse("cs_1", "https://checkout.stripe.com/cs_1"));

        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value("cs_1"))
                .andExpect(jsonPath("$.url").value("https://checkout.stripe.com/cs_1"));

        verify(subscriptionService).createCheckout(eq(userId), argThat(request ->
                "FINANCES".equals(request.planCode()) && "MONTHLY".equals(request.cycle())));
    }

    @Test
    void shouldMapCheckoutErrors() throws Exception {
        when(subscriptionService.createCheckout(eq(userId), any(CheckoutRequest.class)))
                .thenThrow(new PaymentExceptions.BadRequestException("cycle inválido"));
        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"WEEKLY\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("cycle inválido"));

        when(subscriptionService.createCheckout(eq(userId), any(CheckoutRequest.class)))
                .thenThrow(new PaymentExceptions.ConflictException("Usuário já possui assinatura ativa"));
        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isConflict());

        org.mockito.Mockito.doThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("sem stripe"))
                .when(subscriptionService).createCheckout(eq(userId), any(CheckoutRequest.class));
        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isServiceUnavailable());

        org.mockito.Mockito.doThrow(new PaymentExceptions.PaymentGatewayException("falha"))
                .when(subscriptionService).createCheckout(eq(userId), any(CheckoutRequest.class));
        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isBadGateway());

        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldOpenPortalAndMapErrors() throws Exception {
        when(subscriptionService.openPortal(userId))
                .thenReturn(new PortalSessionResponse("https://billing.stripe.com/p/1"));

        mockMvc.perform(post("/subscriptions/portal").header("X-User-ID", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://billing.stripe.com/p/1"));

        org.mockito.Mockito.doThrow(new PaymentExceptions.NotFoundException("sem cliente"))
                .when(subscriptionService).openPortal(userId);
        mockMvc.perform(post("/subscriptions/portal").header("X-User-ID", userId.toString()))
                .andExpect(status().isNotFound());

        org.mockito.Mockito.doThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("sem stripe"))
                .when(subscriptionService).openPortal(userId);
        mockMvc.perform(post("/subscriptions/portal").header("X-User-ID", userId.toString()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void shouldReturnMeForNonAdminAndAdminAndIgnoreQueryUserId() throws Exception {
        UUID other = UUID.randomUUID();
        when(subscriptionService.getMySubscription(userId, false))
                .thenReturn(new SubscriptionMeResponse(userId, false, null, Map.of()));

        mockMvc.perform(get("/subscriptions/me")
                        .param("userId", other.toString())
                        .header("X-User-ID", userId.toString())
                        .header("X-User-Roles", "USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.admin").value(false))
                .andExpect(jsonPath("$.subscription").doesNotExist());

        when(subscriptionService.getMySubscription(userId, true))
                .thenReturn(new SubscriptionMeResponse(userId, true, null, Map.of()));
        mockMvc.perform(get("/subscriptions/me")
                        .header("X-User-ID", userId.toString())
                        .header("X-User-Roles", "USER,ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.admin").value(true));

        verify(subscriptionService).getMySubscription(userId, true);
        verify(subscriptionService, org.mockito.Mockito.never())
                .getMySubscription(eq(other), org.mockito.ArgumentMatchers.anyBoolean());
    }
}
