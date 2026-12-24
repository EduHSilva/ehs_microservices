package com.edu.silva.payments.controllers;

import com.edu.silva.payments.domain.dtos.CreateStudyCreditPurchaseRequest;
import com.edu.silva.payments.domain.dtos.StudyCreditPurchaseResponse;
import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.infra.security.InternalTokenFilter;
import com.edu.silva.payments.services.StudyCreditService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalStudyCreditPurchaseControllerTest {

    private static final String TOKEN = "test-internal-token";

    private StudyCreditService studyCreditService;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        studyCreditService = mock(StudyCreditService.class);
        objectMapper = new ObjectMapper();
        mockMvc = MockMvcBuilders
                .standaloneSetup(new InternalStudyCreditPurchaseController(studyCreditService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .addFilters(new InternalTokenFilter(TOKEN))
                .build();
    }

    private StudyCreditPurchaseResponse response(UUID id, UUID userId) {
        return new StudyCreditPurchaseResponse(
                id, userId, "plink_study", "https://checkout.stripe.com/c/pay/plink_study",
                500L, "BRL", "PENDING", null, Instant.now());
    }

    @Test
    void shouldRejectRequestWithoutInternalToken() throws Exception {
        mockMvc.perform(post("/internal/study/credit-purchases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateStudyCreditPurchaseRequest(UUID.randomUUID(), null))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Acesso interno não autorizado"));

        verify(studyCreditService, never()).createPurchase(any());
    }

    @Test
    void shouldCreateStudyCreditPurchaseWithValidToken() throws Exception {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(studyCreditService.createPurchase(any(CreateStudyCreditPurchaseRequest.class)))
                .thenReturn(response(id, userId));

        mockMvc.perform(post("/internal/study/credit-purchases")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.stripePaymentLinkId").value("plink_study"))
                .andExpect(jsonPath("$.url").value("https://checkout.stripe.com/c/pay/plink_study"))
                .andExpect(jsonPath("$.amountCents").value(500))
                .andExpect(jsonPath("$.currency").value("BRL"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void shouldValidateRequestBody() throws Exception {
        mockMvc.perform(post("/internal/study/credit-purchases")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        verify(studyCreditService, never()).createPurchase(any());
    }

    @Test
    void shouldMapGatewayNotConfiguredAndFailure() throws Exception {
        UUID userId = UUID.randomUUID();
        when(studyCreditService.createPurchase(any(CreateStudyCreditPurchaseRequest.class)))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));

        mockMvc.perform(post("/internal/study/credit-purchases")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isServiceUnavailable());

        when(studyCreditService.createPurchase(any(CreateStudyCreditPurchaseRequest.class)))
                .thenThrow(new PaymentExceptions.PaymentGatewayException("Falha Stripe"));

        mockMvc.perform(post("/internal/study/credit-purchases")
                        .header("X-Internal-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isBadGateway());
    }
}
