package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.AppEntitlement;
import com.edu.silva.payments.domain.dtos.EntitlementsResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.infra.security.InternalTokenFilter;
import com.edu.silva.payments.services.EntitlementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalEntitlementsControllerTest {

    private EntitlementService entitlementService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        entitlementService = mock(EntitlementService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalEntitlementsController(entitlementService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new InternalTokenFilter("internal-secret"))
                .build();
    }

    @Test
    void shouldRequireValidInternalToken() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(get("/internal/entitlements").param("userId", userId.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Acesso interno não autorizado"));

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "wrong"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(entitlementService);
    }

    @Test
    void shouldReturnEntitlementsWithValidToken() throws Exception {
        UUID userId = UUID.randomUUID();
        AppEntitlement free = new AppEntitlement("FREE",
                Map.of("transfers", false), Map.of("accountsPf", 1));
        when(entitlementService.getEntitlements(userId))
                .thenReturn(new EntitlementsResponse(userId, Map.of("FINANCES", free)));

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "internal-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.apps.FINANCES.plan").value("FREE"))
                .andExpect(jsonPath("$.apps.FINANCES.features.transfers").value(false))
                .andExpect(jsonPath("$.apps.FINANCES.limits.accountsPf").value(1));
    }

    @Test
    void shouldRejectMissingOrInvalidUserId() throws Exception {
        mockMvc.perform(get("/internal/entitlements")
                        .header("X-Internal-Token", "internal-secret"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", "not-uuid")
                        .header("X-Internal-Token", "internal-secret"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(entitlementService);
    }
}
