package com.edu.silva.payments.controllers;

import com.edu.silva.payments.exceptions.GlobalExceptionsHandler;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.services.PaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StripeWebhookControllerTest {

    private PaymentService paymentService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        paymentService = mock(PaymentService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new StripeWebhookController(paymentService))
                .setControllerAdvice(new GlobalExceptionsHandler())
                .build();
    }

    private static final String PAYLOAD = "{\"id\":\"evt_1\",\"type\":\"checkout.session.completed\"}";

    @Test
    void shouldPassRawBodyAndSignatureToService() throws Exception {
        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "t=123,v1=abc")
                        .content(PAYLOAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        verify(paymentService).handleWebhook(eq(PAYLOAD), eq("t=123,v1=abc"));
    }

    @Test
    void shouldMapInvalidSignatureAsBadRequest() throws Exception {
        doThrow(new PaymentExceptions.InvalidWebhookSignatureException("Assinatura inválida"))
                .when(paymentService).handleWebhook(eq(PAYLOAD), eq("bad"));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "bad")
                        .content(PAYLOAD))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldMapNotConfiguredAsServiceUnavailable() throws Exception {
        doThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Webhook não configurado"))
                .when(paymentService).handleWebhook(eq(PAYLOAD), eq("sig"));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(PAYLOAD))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void shouldMapCallbackFailureAsInternalServerErrorWithoutLeakingDetails() throws Exception {
        doThrow(new PaymentExceptions.BudgetCallbackException("HTTP 500 em http://internal"))
                .when(paymentService).handleWebhook(eq(PAYLOAD), eq("sig"));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(PAYLOAD))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Falha ao notificar atualização de pagamento"));
    }

    @Test
    void shouldMapStudyCallbackFailureAsInternalServerErrorWithoutLeakingDetails() throws Exception {
        doThrow(new PaymentExceptions.StudyCallbackException("HTTP 500 em http://study"))
                .when(paymentService).handleWebhook(eq(PAYLOAD), eq("sig"));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(PAYLOAD))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Falha ao confirmar crédito de estudo"));
    }

    @Test
    void shouldRejectMissingSignature() throws Exception {
        doThrow(new PaymentExceptions.InvalidWebhookSignatureException("Assinatura inválida"))
                .when(paymentService).handleWebhook(eq(PAYLOAD), eq(null));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAYLOAD))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldPassConnectWebhookRawBodyAndSignatureToService() throws Exception {
        mockMvc.perform(post("/webhooks/stripe/connect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "t=123,v1=connect")
                        .content(PAYLOAD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        verify(paymentService).handleConnectWebhook(eq(PAYLOAD), eq("t=123,v1=connect"));
    }

    @Test
    void shouldMapConnectWebhookErrors() throws Exception {
        doThrow(new PaymentExceptions.InvalidWebhookSignatureException("Assinatura inválida"))
                .when(paymentService).handleConnectWebhook(eq(PAYLOAD), eq("bad"));
        doThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Webhook não configurado"))
                .when(paymentService).handleConnectWebhook(eq(PAYLOAD), eq("sig"));
        doThrow(new PaymentExceptions.BudgetCallbackException("HTTP 500"))
                .when(paymentService).handleConnectWebhook(eq(PAYLOAD), eq("fail"));

        mockMvc.perform(post("/webhooks/stripe/connect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "bad")
                        .content(PAYLOAD))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/webhooks/stripe/connect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(PAYLOAD))
                .andExpect(status().isServiceUnavailable());
        mockMvc.perform(post("/webhooks/stripe/connect")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "fail")
                        .content(PAYLOAD))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Falha ao notificar atualização de pagamento"));
    }
}
