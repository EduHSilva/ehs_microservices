package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.AdminRefundResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionListResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.PaymentsAuthFilter;
import com.edu.silva.payments.services.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminSubscriptionControllerTest {

    private SubscriptionService subscriptionService;
    private MockMvc mockMvc;
    private UUID adminId;
    private UUID userId;
    private UUID subscriptionId;

    @BeforeEach
    void setUp() {
        subscriptionService = mock(SubscriptionService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AdminSubscriptionController(subscriptionService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new PaymentsAuthFilter())
                .build();
        adminId = UUID.randomUUID();
        userId = UUID.randomUUID();
        subscriptionId = UUID.randomUUID();
    }

    private AdminSubscriptionResponse response(String status) {
        return new AdminSubscriptionResponse(subscriptionId, userId, "maria", "maria@example.com",
                "FINANCES", "Finanças", "MONTHLY", status, "active", "cus_1", "sub_1",
                Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-07-01T00:00:00Z"),
                null, false, null, Instant.parse("2026-06-01T00:00:00Z"),
                Instant.parse("2026-06-01T00:00:00Z"));
    }

    @Test
    void shouldForbidNonAdminAndRejectMissingUser() throws Exception {
        mockMvc.perform(get("/admin/subscriptions"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", userId.toString())
                        .header("X-User-Roles", "USER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Acesso restrito a administradores"));

        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/resync")
                        .header("X-User-ID", userId.toString()))
                .andExpect(status().isForbidden());

        verifyNoInteractions(subscriptionService);
    }

    @Test
    void shouldListSubscriptionsForAdminWithFilters() throws Exception {
        when(subscriptionService.listAdmin(1, 50, "ACTIVE", "FINANCES", "MONTHLY", userId))
                .thenReturn(new AdminSubscriptionListResponse(1, 1, 50, List.of(response("ACTIVE"))));

        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "USER,ADMIN")
                        .param("page", "1")
                        .param("size", "50")
                        .param("status", "ACTIVE")
                        .param("planCode", "FINANCES")
                        .param("cycle", "MONTHLY")
                        .param("userId", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(50))
                .andExpect(jsonPath("$.items[0].id").value(subscriptionId.toString()))
                .andExpect(jsonPath("$.items[0].username").value("maria"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"));

        verify(subscriptionService).listAdmin(1, 50, "ACTIVE", "FINANCES", "MONTHLY", userId);
    }

    @Test
    void shouldRejectMalformedAdminListParams() throws Exception {
        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .param("page", "abc"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .param("userId", "not-uuid"))
                .andExpect(status().isBadRequest());

        when(subscriptionService.listAdmin(null, null, "BOGUS", null, null, null))
                .thenThrow(new PaymentExceptions.BadRequestException("status inválido"));
        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .param("status", "BOGUS"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldCancelSubscription() throws Exception {
        when(subscriptionService.cancelSubscription(subscriptionId, true))
                .thenReturn(response("ACTIVE"));

        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/cancel")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"atPeriodEnd\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(subscriptionId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        verify(subscriptionService).cancelSubscription(subscriptionId, true);
    }

    @Test
    void shouldRejectCancelWithoutAtPeriodEnd() throws Exception {
        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/cancel")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/cancel")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(subscriptionService);
    }

    @Test
    void shouldMapAdminOperationErrors() throws Exception {
        when(subscriptionService.cancelSubscription(eq(subscriptionId), any()))
                .thenThrow(new PaymentExceptions.ConflictException("Assinatura já está cancelada"));
        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/cancel")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"atPeriodEnd\":false}"))
                .andExpect(status().isConflict());

        when(subscriptionService.resyncSubscription(subscriptionId))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("sem stripe"));
        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/resync")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isServiceUnavailable());

        when(subscriptionService.refundSubscription(subscriptionId))
                .thenThrow(new PaymentExceptions.NotFoundException("Assinatura não encontrada"));
        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/refund")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRefundAndResync() throws Exception {
        when(subscriptionService.refundSubscription(subscriptionId)).thenReturn(
                new AdminRefundResponse("re_1", "ch_1", "pi_1", 2000L, "BRL", "succeeded"));

        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/refund")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundId").value("re_1"))
                .andExpect(jsonPath("$.amountCents").value(2000));

        when(subscriptionService.resyncSubscription(subscriptionId)).thenReturn(response("ACTIVE"));
        mockMvc.perform(post("/admin/subscriptions/" + subscriptionId + "/resync")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }
}
