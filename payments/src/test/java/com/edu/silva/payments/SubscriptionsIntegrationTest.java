package com.edu.silva.payments;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.PlanResponse;
import com.edu.silva.payments.domain.entities.Subscription;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;
import com.edu.silva.payments.domain.enums.SubscriptionStatus;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCheckoutSessionCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCustomerCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCheckoutSession;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCustomer;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeSubscriptionState;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.repositories.PaymentWebhookEventRepository;
import com.edu.silva.payments.repositories.PlanRepository;
import com.edu.silva.payments.repositories.StripeCustomerRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import com.edu.silva.payments.services.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import com.edu.silva.payments.infra.security.InternalTokenFilter;
import com.edu.silva.payments.infra.security.PaymentsAuthFilter;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class SubscriptionsIntegrationTest {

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
    private PlanRepository planRepository;
    @Autowired
    private StripeCustomerRepository stripeCustomerRepository;
    @Autowired
    private PaymentWebhookEventRepository webhookEventRepository;
    @Autowired
    private SubscriptionService subscriptionService;

    @MockitoBean
    private StripePaymentGateway stripeGateway;
    @MockitoBean
    private UsersClient usersClient;

    @BeforeEach
    void cleanUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(internalTokenFilter, paymentsAuthFilter)
                .build();
        subscriptionRepository.deleteAll();
        stripeCustomerRepository.deleteAll();
        webhookEventRepository.deleteAll();
        lenient().when(usersClient.findProfiles(anyCollection())).thenReturn(Map.of());
    }

    @Test
    void shouldSeedCatalogAndExposePlansOnlyToAuthenticatedUsers() throws Exception {
        List<PlanResponse> seeded = subscriptionService.listPlans();
        assertThat(seeded).extracting(PlanResponse::code)
                .containsExactly("FINANCES", "BUDGETS", "FITNESS", "ALL");
        assertThat(planRepository.count()).isEqualTo(4);
        PlanResponse finances = seeded.get(0);
        assertThat(finances.prices().get("MONTHLY").priceCents()).isEqualTo(2000L);
        assertThat(finances.prices().get("QUARTERLY").priceCents()).isEqualTo(5700L);
        assertThat(finances.prices().get("YEARLY").priceCents()).isEqualTo(21600L);
        assertThat(seeded.get(1).prices().get("MONTHLY").priceCents()).isEqualTo(3000L);
        assertThat(seeded.get(1).prices().get("QUARTERLY").priceCents()).isEqualTo(8550L);
        assertThat(seeded.get(1).prices().get("YEARLY").priceCents()).isEqualTo(32400L);
        assertThat(seeded.get(2).prices().get("MONTHLY").priceCents()).isEqualTo(5000L);
        assertThat(seeded.get(2).prices().get("QUARTERLY").priceCents()).isEqualTo(14250L);
        assertThat(seeded.get(2).prices().get("YEARLY").priceCents()).isEqualTo(54000L);
        assertThat(seeded.get(3).prices().get("MONTHLY").priceCents()).isEqualTo(6000L);
        assertThat(seeded.get(3).prices().get("QUARTERLY").priceCents()).isEqualTo(17100L);
        assertThat(seeded.get(3).prices().get("YEARLY").priceCents()).isEqualTo(64800L);

        mockMvc.perform(get("/plans"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/plans").header("X-User-ID", UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("FINANCES"))
                .andExpect(jsonPath("$[2].code").value("FITNESS"))
                .andExpect(jsonPath("$[3].code").value("ALL"))
                .andExpect(jsonPath("$[3].entitledApps[2]").value("FITNESS"));
    }

    @Test
    void shouldRunCheckoutWebhookEntitlementsAndAdminFlowEndToEnd() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();
        when(usersClient.findProfiles(anyCollection())).thenReturn(Map.of(
                userId, new UserProfile(userId, "Maria", "maria@example.com", List.of("USER"), "ACTIVE")
        ));
        when(stripeGateway.createCustomer(any(CreateCustomerCommand.class)))
                .thenReturn(new CreatedCustomer("cus_int"));
        when(stripeGateway.createCheckoutSession(any(CreateCheckoutSessionCommand.class)))
                .thenReturn(new CreatedCheckoutSession("cs_int", "https://checkout.stripe.com/cs_int",
                        Instant.now().plusSeconds(3600)));

        mockMvc.perform(post("/subscriptions/checkout")
                        .header("X-User-ID", userId.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"FINANCES\",\"cycle\":\"MONTHLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value("cs_int"))
                .andExpect(jsonPath("$.url").value("https://checkout.stripe.com/cs_int"));

        ArgumentCaptor<CreateCustomerCommand> customerCaptor =
                ArgumentCaptor.forClass(CreateCustomerCommand.class);
        verify(stripeGateway).createCustomer(customerCaptor.capture());
        assertThat(customerCaptor.getValue().email()).isEqualTo("maria@example.com");
        assertThat(customerCaptor.getValue().name()).isEqualTo("Maria");

        assertThat(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId))
                .hasSize(1)
                .first()
                .satisfies(subscription -> {
                    assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.PENDING);
                    assertThat(subscription.getPlanCode()).isEqualTo("FINANCES");
                    assertThat(subscription.getCycle()).isEqualTo(SubscriptionCycle.MONTHLY);
                    assertThat(subscription.getStripeCheckoutSessionId()).isEqualTo("cs_int");
                });
        Subscription pending = subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId).get(0);

        String payload = "{\"id\":\"evt_sub_1\",\"type\":\"checkout.session.completed\"}";
        StripeWebhookEvent completed = new StripeWebhookEvent(
                "evt_sub_1", "checkout.session.completed", null, "paid", null, "brl", "complete",
                "sub_int", "cus_int", "cs_int", userId.toString(), "FINANCES", "MONTHLY");
        StripeSubscriptionState activeState = new StripeSubscriptionState(
                "sub_int", "cus_int", "active", "price_finances_monthly",
                Instant.now().minusSeconds(60), Instant.now().plusSeconds(2592000), false,
                Instant.now().plusSeconds(259200),
                Map.of("userId", userId.toString(), "planCode", "FINANCES", "cycle", "MONTHLY"));
        when(stripeGateway.verifyAndParseWebhook(payload, "sig")).thenReturn(completed);
        when(stripeGateway.retrieveSubscription("sub_int")).thenReturn(activeState);

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(true));

        Subscription activated = subscriptionRepository.findById(pending.getId()).orElseThrow();
        assertThat(activated.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(activated.getStripeSubscriptionId()).isEqualTo("sub_int");
        assertThat(activated.getStripeCustomerId()).isEqualTo("cus_int");
        assertThat(stripeCustomerRepository.findByUserId(userId))
                .isPresent()
                .get()
                .extracting(customer -> customer.getStripeCustomerId())
                .isEqualTo("cus_int");

        // Reentrega do mesmo evento é idempotente e não refaz a consulta ao Stripe.
        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(payload))
                .andExpect(status().isOk());
        verify(stripeGateway, times(1)).retrieveSubscription("sub_int");

        // Entitlements internos exigem token interno e refletem o plano ativo.
        mockMvc.perform(get("/internal/entitlements").param("userId", userId.toString()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apps.FINANCES.plan").value("PAY"))
                .andExpect(jsonPath("$.apps.FINANCES.features.transfers").value(true))
                .andExpect(jsonPath("$.apps.FINANCES.limits.accountsPf").value(nullValue()))
                .andExpect(jsonPath("$.apps.BUDGETS.plan").value("FREE"))
                .andExpect(jsonPath("$.apps.FITNESS.plan").value("FREE"))
                .andExpect(jsonPath("$.apps.STUDY").doesNotExist());

        // Me não expõe ids internos do Stripe.
        mockMvc.perform(get("/subscriptions/me").header("X-User-ID", userId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.admin").value(false))
                .andExpect(jsonPath("$.subscription.planCode").value("FINANCES"))
                .andExpect(jsonPath("$.subscription.status").value("ACTIVE"))
                .andExpect(jsonPath("$.subscription.stripeSubscriptionId").doesNotExist());

        // Admin list exige ADMIN (filtro do próprio serviço).
        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "USER"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/subscriptions")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].planCode").value("FINANCES"))
                .andExpect(jsonPath("$.items[0].status").value("ACTIVE"));

        // Cancelamento imediato via admin revoga entitlements.
        StripeSubscriptionState canceledState = new StripeSubscriptionState(
                "sub_int", "cus_int", "canceled", "price_finances_monthly",
                activeState.currentPeriodStart(), activeState.currentPeriodEnd(), false, null, Map.of());
        when(stripeGateway.cancelSubscription("sub_int")).thenReturn(canceledState);
        mockMvc.perform(post("/admin/subscriptions/" + pending.getId() + "/cancel")
                        .header("X-User-ID", adminId.toString())
                        .header("X-User-Roles", "ADMIN")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"atPeriodEnd\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"));

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apps.FINANCES.plan").value("FREE"));
    }

    @Test
    void shouldMapInvalidWebhookSignatureToBadRequest() throws Exception {
        when(stripeGateway.verifyAndParseWebhook("payload", "bad"))
                .thenThrow(new com.edu.silva.payments.exceptions.PaymentExceptions
                        .InvalidWebhookSignatureException("Assinatura inválida"));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "bad")
                        .content("payload"))
                .andExpect(status().isBadRequest());

        assertThat(webhookEventRepository.count()).isZero();
    }

    @Test
    void shouldApplyWebhookPastDueGraceAndPersistPeriods() throws Exception {
        UUID userId = UUID.randomUUID();
        Subscription subscription = new Subscription();
        subscription.setUserId(userId);
        subscription.setPlanCode("ALL");
        subscription.setCycle(SubscriptionCycle.MONTHLY);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setStripeSubscriptionId("sub_grace");
        subscription.setStripeCustomerId("cus_grace");
        subscription = subscriptionRepository.saveAndFlush(subscription);

        String payload = "{\"id\":\"evt_fail_1\",\"type\":\"invoice.payment_failed\"}";
        when(stripeGateway.verifyAndParseWebhook(payload, "sig")).thenReturn(new StripeWebhookEvent(
                "evt_fail_1", "invoice.payment_failed", null, null, null, null, null,
                "sub_grace", "cus_grace", null, null, null, null));
        Instant now = Instant.now();
        when(stripeGateway.retrieveSubscription("sub_grace")).thenReturn(new StripeSubscriptionState(
                "sub_grace", "cus_grace", "past_due", "price_all_monthly",
                now.minusSeconds(86400), now.plusSeconds(2592000), false, null, Map.of()));

        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "sig")
                        .content(payload))
                .andExpect(status().isOk());

        Subscription grace = subscriptionRepository.findById(subscription.getId()).orElseThrow();
        assertThat(grace.getStatus()).isEqualTo(SubscriptionStatus.GRACE);
        assertThat(grace.getStripeStatus()).isEqualTo("past_due");
        assertThat(grace.getGraceUntil()).isNotNull().isAfter(Instant.now());

        mockMvc.perform(get("/internal/entitlements")
                        .param("userId", userId.toString())
                        .header("X-Internal-Token", "test-internal-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apps.FINANCES.plan").value("PAY"))
                .andExpect(jsonPath("$.apps.BUDGETS.plan").value("PAY"))
                .andExpect(jsonPath("$.apps.FITNESS.plan").value("PAY"));
    }
}
