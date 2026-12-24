package com.edu.silva.payments;

import com.edu.silva.payments.domain.entities.StripeCustomer;
import com.edu.silva.payments.repositories.PaymentWebhookEventRepository;
import com.edu.silva.payments.repositories.StripeCustomerRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import com.edu.silva.payments.infra.security.InternalTokenFilter;
import com.edu.silva.payments.infra.security.PaymentsAuthFilter;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sem {@code STRIPE_SECRET_KEY}/{@code STRIPE_WEBHOOK_SECRET} o serviço sobe e as
 * rotas que falam com o Stripe respondem 503 (mesmo padrão da criação de link).
 */
@SpringBootTest
@ActiveProfiles("test")
class SubscriptionsNoStripeConfigIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private PaymentsAuthFilter paymentsAuthFilter;
    @Autowired
    private InternalTokenFilter internalTokenFilter;
    private MockMvc mockMvc;
    @Autowired
    private SubscriptionRepository subscriptionRepository;
    @Autowired
    private StripeCustomerRepository stripeCustomerRepository;
    @Autowired
    private PaymentWebhookEventRepository webhookEventRepository;

    @BeforeEach
    void cleanUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(internalTokenFilter, paymentsAuthFilter)
                .build();
        subscriptionRepository.deleteAll();
        stripeCustomerRepository.deleteAll();
        webhookEventRepository.deleteAll();
    }

    @Test
    void shouldReturnServiceUnavailableForCheckoutWhenStripeNotConfigured() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isServiceUnavailable());

        assertThat(subscriptionRepository.count()).isZero();
    }

    @Test
    void shouldReturnServiceUnavailableForPortalWhenStripeNotConfigured() throws Exception {
        UUID userId = UUID.randomUUID();
        StripeCustomer customer = new StripeCustomer();
        customer.setUserId(userId);
        customer.setStripeCustomerId("cus_existing");
        stripeCustomerRepository.saveAndFlush(customer);

        mockMvc.perform(post("/subscriptions/portal").header("X-User-ID", userId.toString()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void shouldReturnServiceUnavailableForWebhookWhenSecretMissing() throws Exception {
        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content("{\"id\":\"evt_x\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void shouldKeepAdminAndInternalReadRoutesWorkingWithoutStripe() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apps.FINANCES.plan").value("FREE"));
    }
}
