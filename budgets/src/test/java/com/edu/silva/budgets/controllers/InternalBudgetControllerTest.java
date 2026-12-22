package com.edu.silva.budgets.controllers;

import com.edu.silva.budgets.domain.dtos.requests.InternalPaymentStatusRequestDTO;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.budgets.infra.exceptions.GlobalExceptionsHandler;
import com.edu.silva.budgets.infra.security.InternalTokenFilter;
import com.edu.silva.budgets.services.BudgetService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalBudgetControllerTest {

    private static final String TOKEN = "test-internal-token";

    private BudgetService service;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        service = mock(BudgetService.class);
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalBudgetController(service))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new InternalTokenFilter(TOKEN, objectMapper))
                .build();
    }

    private String body(UUID budgetId) throws Exception {
        return objectMapper.writeValueAsString(new InternalPaymentStatusRequestDTO(
                budgetId, "plink_123", "PAID", Instant.parse("2026-01-10T12:00:00Z")));
    }

    @Test
    void shouldRejectCallbackWithoutInternalToken() throws Exception {
        mockMvc.perform(post("/internal/budgets/payment-status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID())))
                .andExpect(status().isForbidden());

        verify(service, never()).updatePaymentStatus(any());
    }

    @Test
    void shouldUpdatePaymentStatusWithValidToken() throws Exception {
        UUID budgetId = UUID.randomUUID();

        mockMvc.perform(post("/internal/budgets/payment-status")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(budgetId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Payment status updated"));

        verify(service).updatePaymentStatus(any(InternalPaymentStatusRequestDTO.class));
    }

    @Test
    void shouldValidateRequestBody() throws Exception {
        String invalid = objectMapper.writeValueAsString(new InternalPaymentStatusRequestDTO(
                null, "plink_123", " ", null));

        mockMvc.perform(post("/internal/budgets/payment-status")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        verify(service, never()).updatePaymentStatus(any());
    }

    @Test
    void shouldMapInvalidStatusFromServiceAsBadRequest() throws Exception {
        doThrow(new CustomExceptions.BadRequestException("Status de pagamento inválido"))
                .when(service).updatePaymentStatus(any());

        mockMvc.perform(post("/internal/budgets/payment-status")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Status de pagamento inválido"));
    }

    @Test
    void shouldMapMissingBudgetAsNotFound() throws Exception {
        UUID budgetId = UUID.randomUUID();
        doThrow(new CustomExceptions.EntityNotFoundException("Budget", budgetId))
                .when(service).updatePaymentStatus(any());

        mockMvc.perform(post("/internal/budgets/payment-status")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(budgetId)))
                .andExpect(status().isNotFound());
    }
}
