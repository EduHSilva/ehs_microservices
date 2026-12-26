package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CreatePaymentLinkRequest;
import com.edu.silva.payments.domain.dtos.PaymentLinkResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.InternalTokenFilter;
import com.edu.silva.payments.services.PaymentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalPaymentLinkControllerTest {

    private static final String TOKEN = "test-internal-token";

    private PaymentService paymentService;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        paymentService = mock(PaymentService.class);
        objectMapper = new ObjectMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(new InternalPaymentLinkController(paymentService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new InternalTokenFilter(TOKEN))
                .build();
    }

    private String validBody() throws Exception {
        return objectMapper.writeValueAsString(new CreatePaymentLinkRequest(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Cliente",
                "cliente@example.com",
                12345L,
                "BRL",
                "Orçamento",
                "https://app.example.com/app/budgets/approval/token"
        ));
    }

    private PaymentLinkResponse response(UUID id) {
        return new PaymentLinkResponse(
                UUID.randomUUID(), id, "plink_123", "https://checkout.stripe.com/c/pay/plink_123",
                12345L, 12345L, 0L, "BRL", "ACTIVE", null, Instant.now()
        );
    }

    @Test
    void shouldRejectRequestWithoutInternalToken() throws Exception {
        mockMvc.perform(post("/internal/payment-links")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Acesso interno não autorizado"));

        verify(paymentService, never()).createPaymentLink(any());
    }

    @Test
    void shouldCreatePaymentLinkWithValidToken() throws Exception {
        UUID budgetId = UUID.randomUUID();
        when(paymentService.createPaymentLink(any(CreatePaymentLinkRequest.class)))
                .thenReturn(response(budgetId));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetId").value(budgetId.toString()))
                .andExpect(jsonPath("$.stripePaymentLinkId").value("plink_123"))
                .andExpect(jsonPath("$.url").value("https://checkout.stripe.com/c/pay/plink_123"))
                .andExpect(jsonPath("$.amountCents").value(12345))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void shouldValidateRequestBody() throws Exception {
        String invalid = objectMapper.writeValueAsString(new CreatePaymentLinkRequest(
                null, UUID.randomUUID(), null, null, null, 0L, "USD", null, null));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalid))
                .andExpect(status().isBadRequest());

        verify(paymentService, never()).createPaymentLink(any());
    }

    @Test
    void shouldReturnBadRequestForMalformedJson() throws Exception {
        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldMapBadRequestFromService() throws Exception {
        when(paymentService.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.BadRequestException("Moeda não suportada"));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Moeda não suportada"));
    }

    @Test
    void shouldMapConflictFromService() throws Exception {
        when(paymentService.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.ConflictException("Orçamento já pago"));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isConflict());
    }

    @Test
    void shouldMapNotConfiguredAsServiceUnavailable() throws Exception {
        when(paymentService.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void shouldMapGatewayFailureAsBadGateway() throws Exception {
        when(paymentService.createPaymentLink(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayException("Falha no provedor"));

        mockMvc.perform(post("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody()))
                .andExpect(status().isBadGateway());
    }

    @Test
    void shouldReturnCurrentPaymentLink() throws Exception {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(paymentService.getCurrentPaymentLink(budgetId, userId)).thenReturn(response(budgetId));

        mockMvc.perform(get("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .param("budgetId", budgetId.toString())
                        .param("userId", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stripePaymentLinkId").value("plink_123"));
    }

    @Test
    void shouldReturnNotFoundWhenNoCurrentLink() throws Exception {
        UUID budgetId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(paymentService.getCurrentPaymentLink(budgetId, userId))
                .thenThrow(new PaymentExceptions.NotFoundException("Nenhum link"));

        mockMvc.perform(get("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .param("budgetId", budgetId.toString())
                        .param("userId", userId.toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRejectInvalidUuidQueryParamAsBadRequest() throws Exception {
        mockMvc.perform(get("/internal/payment-links")
                        .header("X-Internal-Token", TOKEN)
                        .param("budgetId", "not-a-uuid")
                        .param("userId", UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest());
    }
}
