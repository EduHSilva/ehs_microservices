package com.edu.silva.payments.services;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.AdminRefundResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionListResponse;
import com.edu.silva.payments.domain.dtos.AdminSubscriptionResponse;
import com.edu.silva.payments.domain.dtos.AppEntitlement;
import com.edu.silva.payments.domain.dtos.CheckoutRequest;
import com.edu.silva.payments.domain.dtos.CheckoutSessionResponse;
import com.edu.silva.payments.domain.dtos.PlanResponse;
import com.edu.silva.payments.domain.dtos.PortalSessionResponse;
import com.edu.silva.payments.domain.dtos.SubscriptionMeResponse;
import com.edu.silva.payments.domain.entities.Plan;
import com.edu.silva.payments.domain.entities.StripeCustomer;
import com.edu.silva.payments.domain.entities.Subscription;
import com.edu.silva.payments.domain.enums.PlanCode;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;
import com.edu.silva.payments.domain.enums.SubscriptionStatus;
import com.edu.silva.payments.exceptions.PaymentExceptions;
import com.edu.silva.payments.gateway.StripePaymentGateway;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCheckoutSessionCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreateCustomerCommand;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCheckoutSession;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedCustomer;
import com.edu.silva.payments.gateway.StripePaymentGateway.CreatedPortalSession;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeRefund;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeSubscriptionState;
import com.edu.silva.payments.gateway.StripePaymentGateway.StripeWebhookEvent;
import com.edu.silva.payments.infra.config.SubscriptionSettings;
import com.edu.silva.payments.repositories.PlanRepository;
import com.edu.silva.payments.repositories.StripeCustomerRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");

    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private PlanRepository planRepository;
    @Mock
    private StripeCustomerRepository stripeCustomerRepository;
    @Mock
    private EntitlementService entitlementService;
    @Mock
    private StripePaymentGateway stripeGateway;
    @Mock
    private UsersClient usersClient;

    private SubscriptionService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        service = new SubscriptionService(
                subscriptionRepository,
                planRepository,
                stripeCustomerRepository,
                entitlementService,
                stripeGateway,
                settings(1),
                usersClient,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        userId = UUID.randomUUID();

        lenient().when(planRepository.findAll()).thenReturn(List.of(
                plan("FINANCES", "Finanças", "FINANCES"),
                plan("BUDGETS", "Orçamentos", "FINANCES,BUDGETS"),
                plan("ALL", "Tudo", "FINANCES,BUDGETS,FITNESS")
        ));
        lenient().when(usersClient.findProfiles(anyCollection())).thenReturn(Map.of());
        lenient().when(entitlementService.computeForUser(any(), anyBoolean()))
                .thenReturn(Map.of("FINANCES", new AppEntitlement("FREE", Map.of(), Map.of())));
    }

    private SubscriptionService newService(int graceDays) {
        return new SubscriptionService(
                subscriptionRepository,
                planRepository,
                stripeCustomerRepository,
                entitlementService,
                stripeGateway,
                settings(graceDays),
                usersClient,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    private SubscriptionSettings settings(int graceDays) {
        Map<PlanCode, Map<SubscriptionCycle, String>> prices = new EnumMap<>(PlanCode.class);
        Map<SubscriptionCycle, String> finances = new EnumMap<>(SubscriptionCycle.class);
        finances.put(SubscriptionCycle.MONTHLY, "price_finances_monthly");
        finances.put(SubscriptionCycle.QUARTERLY, "price_finances_quarterly");
        finances.put(SubscriptionCycle.YEARLY, "price_finances_yearly");
        prices.put(PlanCode.FINANCES, finances);

        Map<SubscriptionCycle, String> budgets = new EnumMap<>(SubscriptionCycle.class);
        budgets.put(SubscriptionCycle.MONTHLY, "price_budgets_monthly");
        budgets.put(SubscriptionCycle.QUARTERLY, "price_budgets_quarterly");
        budgets.put(SubscriptionCycle.YEARLY, "price_budgets_yearly");
        prices.put(PlanCode.BUDGETS, budgets);

        Map<SubscriptionCycle, String> all = new EnumMap<>(SubscriptionCycle.class);
        all.put(SubscriptionCycle.MONTHLY, "price_all_monthly");
        all.put(SubscriptionCycle.QUARTERLY, "price_all_quarterly");
        all.put(SubscriptionCycle.YEARLY, "price_all_yearly");
        prices.put(PlanCode.ALL, all);

        return new SubscriptionSettings(graceDays, 3, "http://localhost", "", "", "", prices);
    }

    private Plan plan(String code, String name, String apps) {
        Plan plan = new Plan();
        plan.setCode(code);
        plan.setName(name);
        plan.setDescription("Descrição " + code);
        plan.setPriceMonthlyCents(1000L);
        plan.setPriceQuarterlyCents(2000L);
        plan.setPriceYearlyCents(3000L);
        plan.setTrialDays(3);
        plan.setEntitledApps(apps);
        plan.setActive(true);
        plan.setSortOrder(1);
        return plan;
    }

    private Subscription subscription(SubscriptionStatus status) {
        Subscription subscription = new Subscription();
        subscription.setId(UUID.randomUUID());
        subscription.setUserId(userId);
        subscription.setPlanCode("FINANCES");
        subscription.setCycle(SubscriptionCycle.MONTHLY);
        subscription.setStatus(status);
        subscription.setStripeCustomerId("cus_1");
        subscription.setCreatedDate(NOW.minusSeconds(3600));
        subscription.setUpdatedDate(NOW.minusSeconds(3600));
        return subscription;
    }

    private SubscriptionSettings withoutPrices() {
        return new SubscriptionSettings(1, 3, "http://localhost", "", "", "", Map.of());
    }

    private StripeSubscriptionState state(String subscriptionId, String status) {
        return new StripeSubscriptionState(
                subscriptionId,
                "cus_1",
                status,
                "price_finances_monthly",
                NOW.minusSeconds(86400),
                NOW.plusSeconds(2592000),
                false,
                null,
                Map.of()
        );
    }

    // ------------------------------------------------------------------
    // Catálogo
    // ------------------------------------------------------------------

    @Test
    void shouldListActivePlansSortedWithPricesAndEntitledApps() {
        Plan budgets = plan("BUDGETS", "Orçamentos", "FINANCES,BUDGETS");
        budgets.setPriceMonthlyCents(3000L);
        budgets.setPriceQuarterlyCents(8550L);
        budgets.setPriceYearlyCents(32400L);
        Plan finances = plan("FINANCES", "Finanças", "FINANCES");
        finances.setPriceMonthlyCents(2000L);
        finances.setPriceQuarterlyCents(5700L);
        finances.setPriceYearlyCents(21600L);
        Plan fitness = plan("FITNESS", "Fitness", "FITNESS");
        fitness.setPriceMonthlyCents(5000L);
        fitness.setPriceQuarterlyCents(14250L);
        fitness.setPriceYearlyCents(54000L);
        Plan all = plan("ALL", "Tudo", "FINANCES,BUDGETS,FITNESS");
        all.setPriceMonthlyCents(6000L);
        all.setPriceQuarterlyCents(17100L);
        all.setPriceYearlyCents(64800L);
        when(planRepository.findByActiveTrueOrderBySortOrderAsc())
                .thenReturn(List.of(finances, budgets, fitness, all));

        List<PlanResponse> plans = service.listPlans();

        assertThat(plans).extracting(PlanResponse::code)
                .containsExactly("FINANCES", "BUDGETS", "FITNESS", "ALL");
        PlanResponse financesResponse = plans.get(0);
        assertThat(financesResponse.trialDays()).isEqualTo(3);
        assertThat(financesResponse.entitledApps()).containsExactly("FINANCES");
        assertThat(financesResponse.prices().get("MONTHLY").priceCents()).isEqualTo(2000L);
        assertThat(financesResponse.prices().get("QUARTERLY").priceCents()).isEqualTo(5700L);
        assertThat(financesResponse.prices().get("YEARLY").priceCents()).isEqualTo(21600L);
        assertThat(financesResponse.prices().get("MONTHLY").currency()).isEqualTo("BRL");
        assertThat(plans.get(1).entitledApps()).containsExactly("FINANCES", "BUDGETS");
        assertThat(plans.get(2).entitledApps()).containsExactly("FITNESS");
        assertThat(plans.get(2).prices().get("MONTHLY").priceCents()).isEqualTo(5000L);
        assertThat(plans.get(2).prices().get("QUARTERLY").priceCents()).isEqualTo(14250L);
        assertThat(plans.get(2).prices().get("YEARLY").priceCents()).isEqualTo(54000L);
        assertThat(plans.get(3).entitledApps()).containsExactly("FINANCES", "BUDGETS", "FITNESS");
        assertThat(plans.get(3).prices().get("YEARLY").priceCents()).isEqualTo(64800L);
    }

    // ------------------------------------------------------------------
    // Checkout
    // ------------------------------------------------------------------

    @Test
    void shouldCreateCheckoutForKeyCustomerAndPersistPending() {
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(stripeGateway.createCustomer(any())).thenReturn(new CreatedCustomer("cus_new"));
        when(stripeGateway.createCheckoutSession(any())).thenReturn(
                new CreatedCheckoutSession("cs_1", "https://checkout.stripe.com/cs_1",
                        NOW.plusSeconds(1800)));
        when(subscriptionRepository.saveAndFlush(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CheckoutSessionResponse response = service.createCheckout(
                userId, new CheckoutRequest(" finances ", " monthly "));

        assertThat(response.sessionId()).isEqualTo("cs_1");
        assertThat(response.url()).isEqualTo("https://checkout.stripe.com/cs_1");

        ArgumentCaptor<CreateCustomerCommand> customerCaptor =
                ArgumentCaptor.forClass(CreateCustomerCommand.class);
        verify(stripeGateway).createCustomer(customerCaptor.capture());
        assertThat(customerCaptor.getValue().userId()).isEqualTo(userId.toString());
        assertThat(customerCaptor.getValue().metadata()).containsEntry("userId", userId.toString());

        ArgumentCaptor<CreateCheckoutSessionCommand> sessionCaptor =
                ArgumentCaptor.forClass(CreateCheckoutSessionCommand.class);
        verify(stripeGateway).createCheckoutSession(sessionCaptor.capture());
        CreateCheckoutSessionCommand command = sessionCaptor.getValue();
        assertThat(command.stripeCustomerId()).isEqualTo("cus_new");
        assertThat(command.stripePriceId()).isEqualTo("price_finances_monthly");
        assertThat(command.successUrl()).isEqualTo("http://localhost/app/finances/?checkout=success");
        assertThat(command.cancelUrl()).isEqualTo("http://localhost/app/finances/?checkout=cancel");
        assertThat(command.trialPeriodDays()).isEqualTo(3);
        assertThat(command.clientReferenceId()).isEqualTo(userId.toString());
        assertThat(command.metadata())
                .containsEntry("userId", userId.toString())
                .containsEntry("planCode", "FINANCES")
                .containsEntry("cycle", "MONTHLY");

        ArgumentCaptor<Subscription> subCaptor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).saveAndFlush(subCaptor.capture());
        Subscription saved = subCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getPlanCode()).isEqualTo("FINANCES");
        assertThat(saved.getCycle()).isEqualTo(SubscriptionCycle.MONTHLY);
        assertThat(saved.getStatus()).isEqualTo(SubscriptionStatus.PENDING);
        assertThat(saved.getStripeCustomerId()).isEqualTo("cus_new");
        assertThat(saved.getStripeCheckoutSessionId()).isEqualTo("cs_1");
        assertThat(saved.getCheckoutExpiresAt()).isEqualTo(NOW.plusSeconds(1800));
        verify(stripeCustomerRepository).save(any(StripeCustomer.class));
    }

    @Test
    void shouldReuseExistingCustomerAndYearlyPriceForBudgets() {
        when(planRepository.findById("BUDGETS")).thenReturn(Optional.of(plan("BUDGETS", "Orçamentos", "FINANCES,BUDGETS")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(userId);
        mapping.setStripeCustomerId("cus_existing");
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.of(mapping));
        when(stripeGateway.createCheckoutSession(any())).thenReturn(
                new CreatedCheckoutSession("cs_2", "https://checkout.stripe.com/cs_2", null));
        when(subscriptionRepository.saveAndFlush(any(Subscription.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.createCheckout(userId, new CheckoutRequest("budgets", "yearly"));

        verify(stripeGateway, never()).createCustomer(any());
        ArgumentCaptor<CreateCheckoutSessionCommand> sessionCaptor =
                ArgumentCaptor.forClass(CreateCheckoutSessionCommand.class);
        verify(stripeGateway).createCheckoutSession(sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().stripeCustomerId()).isEqualTo("cus_existing");
        assertThat(sessionCaptor.getValue().stripePriceId()).isEqualTo("price_budgets_yearly");
        assertThat(sessionCaptor.getValue().successUrl())
                .isEqualTo("http://localhost/app/budgets/?checkout=success");
        ArgumentCaptor<Subscription> subCaptor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).saveAndFlush(subCaptor.capture());
        assertThat(subCaptor.getValue().getCycle()).isEqualTo(SubscriptionCycle.YEARLY);
        assertThat(subCaptor.getValue().getCheckoutExpiresAt()).isEqualTo(NOW.plusSeconds(86400));
    }

    @Test
    void shouldRejectInvalidPlanOrCycle() {
        assertThatThrownBy(() -> service.createCheckout(userId, null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createCheckout(userId, new CheckoutRequest("UNKNOWN", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.createCheckout(userId, new CheckoutRequest("FINANCES", "WEEKLY")))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        verifyNoInteractions(stripeGateway, subscriptionRepository);
    }

    @Test
    void shouldReturnNotConfiguredWhenPriceMissing() {
        SubscriptionService noPriceService = new SubscriptionService(
                subscriptionRepository, planRepository, stripeCustomerRepository,
                entitlementService, stripeGateway, withoutPrices(), usersClient,
                Clock.fixed(NOW, ZoneOffset.UTC));
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));

        assertThatThrownBy(() -> noPriceService.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldPropagateNotConfiguredFromStripeOnCheckout() {
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(stripeGateway.createCustomer(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("Stripe não configurado"));

        assertThatThrownBy(() -> service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);
        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldMapStripeCheckoutFailureToPaymentGatewayException() {
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(stripeGateway.createCustomer(any())).thenReturn(new CreatedCustomer("cus_new"));
        when(stripeGateway.createCheckoutSession(any()))
                .thenThrow(new PaymentExceptions.PaymentGatewayException("Falha no Stripe"));

        assertThatThrownBy(() -> service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class);
        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldConflictWhenUserHasActiveSubscription() {
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId))
                .thenReturn(List.of(subscription(SubscriptionStatus.ACTIVE)));

        assertThatThrownBy(() -> service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.ConflictException.class);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldConflictWhenUserIsInGrace() {
        Subscription grace = subscription(SubscriptionStatus.GRACE);
        grace.setGraceUntil(NOW.plusSeconds(60));
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of(grace));

        assertThatThrownBy(() -> service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.ConflictException.class);
    }

    @Test
    void shouldConflictWhenPendingCheckoutIsStillValid() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setCheckoutExpiresAt(NOW.plusSeconds(60));
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of(pending));

        assertThatThrownBy(() -> service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY")))
                .isInstanceOf(PaymentExceptions.ConflictException.class);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldCancelExpiredPendingCheckoutAndAllowNewOne() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setCheckoutExpiresAt(NOW.minusSeconds(1));
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of(pending));
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(userId);
        mapping.setStripeCustomerId("cus_1");
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.of(mapping));
        when(stripeGateway.createCheckoutSession(any())).thenReturn(
                new CreatedCheckoutSession("cs_new", "https://checkout.stripe.com/cs_new", null));

        CheckoutSessionResponse response = service.createCheckout(
                userId, new CheckoutRequest("FINANCES", "MONTHLY"));

        assertThat(response.sessionId()).isEqualTo("cs_new");
        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        verify(subscriptionRepository).save(pending);
        verify(subscriptionRepository).saveAndFlush(any(Subscription.class));
    }

    // ------------------------------------------------------------------
    // Portal / me
    // ------------------------------------------------------------------

    @Test
    void shouldOpenPortalForExistingCustomer() {
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(userId);
        mapping.setStripeCustomerId("cus_1");
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.of(mapping));
        when(stripeGateway.createPortalSession("cus_1", "http://localhost/app/"))
                .thenReturn(new CreatedPortalSession("https://billing.stripe.com/p/session"));

        PortalSessionResponse response = service.openPortal(userId);

        assertThat(response.url()).isEqualTo("https://billing.stripe.com/p/session");
    }

    @Test
    void shouldReturnNotFoundWhenPortalHasNoCustomer() {
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.openPortal(userId))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldPropagatePortalErrors() {
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(userId);
        mapping.setStripeCustomerId("cus_1");
        when(stripeCustomerRepository.findByUserId(userId)).thenReturn(Optional.of(mapping));
        when(stripeGateway.createPortalSession(anyString(), anyString()))
                .thenThrow(new PaymentExceptions.PaymentGatewayNotConfiguredException("sem stripe"));

        assertThatThrownBy(() -> service.openPortal(userId))
                .isInstanceOf(PaymentExceptions.PaymentGatewayNotConfiguredException.class);

        org.mockito.Mockito.doThrow(new PaymentExceptions.PaymentGatewayException("falha"))
                .when(stripeGateway).createPortalSession(anyString(), anyString());

        assertThatThrownBy(() -> service.openPortal(userId))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class);
    }

    @Test
    void shouldReturnFreeMeWithoutSubscription() {
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());

        SubscriptionMeResponse response = service.getMySubscription(userId, false);

        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.admin()).isFalse();
        assertThat(response.subscription()).isNull();
        assertThat(response.apps()).containsKey("FINANCES");
    }

    @Test
    void shouldReturnActiveSummaryForMe() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_secret");
        active.setCurrentPeriodStart(NOW.minusSeconds(1000));
        active.setCurrentPeriodEnd(NOW.plusSeconds(2000));
        active.setTrialEnd(NOW.plusSeconds(500));
        active.setCancelAtPeriodEnd(true);
        when(planRepository.findById("FINANCES")).thenReturn(Optional.of(plan("FINANCES", "Finanças", "FINANCES")));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of(active));

        SubscriptionMeResponse response = service.getMySubscription(userId, false);

        assertThat(response.admin()).isFalse();
        assertThat(response.subscription()).isNotNull();
        assertThat(response.subscription().planCode()).isEqualTo("FINANCES");
        assertThat(response.subscription().planName()).isEqualTo("Finanças");
        assertThat(response.subscription().cycle()).isEqualTo("MONTHLY");
        assertThat(response.subscription().status()).isEqualTo("ACTIVE");
        assertThat(response.subscription().currentPeriodEnd()).isEqualTo(NOW.plusSeconds(2000));
        assertThat(response.subscription().cancelAtPeriodEnd()).isTrue();
        assertThat(response.subscription().trialEnd()).isEqualTo(NOW.plusSeconds(500));
    }

    @Test
    void shouldReturnAdminFlagAndPaidAppsForAdminMe() {
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        Map<String, AppEntitlement> pay = Map.of("FINANCES", new AppEntitlement("PAY", Map.of(), Map.of()));
        when(entitlementService.computeForUser(userId, true)).thenReturn(pay);

        SubscriptionMeResponse response = service.getMySubscription(userId, true);

        assertThat(response.admin()).isTrue();
        assertThat(response.subscription()).isNull();
        assertThat(response.apps()).isEqualTo(pay);
    }

    // ------------------------------------------------------------------
    // ADMIN: list
    // ------------------------------------------------------------------

    @Test
    void shouldListAdminWithPaginationAndUserEnrichment() {
        UUID otherUser = UUID.randomUUID();
        Subscription first = subscription(SubscriptionStatus.ACTIVE);
        Subscription second = subscription(SubscriptionStatus.GRACE);
        second.setUserId(otherUser);
        second.setGraceUntil(NOW.plusSeconds(600));
        Subscription third = subscription(SubscriptionStatus.CANCELED);
        when(subscriptionRepository.findAll(ArgumentMatchersHelper.anySpec(), any(Sort.class)))
                .thenReturn(List.of(first, second, third));
        when(usersClient.findProfiles(anyCollection())).thenReturn(Map.of(
                userId, new UserProfile(userId, "maria", "maria@example.com", List.of("USER"), "ACTIVE"),
                otherUser, new UserProfile(otherUser, "joao", "joao@example.com", List.of("USER"), "ACTIVE")
        ));

        AdminSubscriptionListResponse response = service.listAdmin(0, 2, null, null, null, null);

        assertThat(response.total()).isEqualTo(3);
        assertThat(response.page()).isEqualTo(0);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.items()).hasSize(2);
        AdminSubscriptionResponse item = response.items().get(0);
        assertThat(item.userId()).isEqualTo(userId);
        assertThat(item.username()).isEqualTo("maria");
        assertThat(item.email()).isEqualTo("maria@example.com");
        assertThat(item.planName()).isEqualTo("Finanças");
        assertThat(item.status()).isEqualTo("ACTIVE");
        assertThat(item.stripeCustomerId()).isEqualTo("cus_1");
    }

    @Test
    void shouldClampPageSizeAndFilterByEffectiveStatus() {
        Subscription validGrace = subscription(SubscriptionStatus.GRACE);
        validGrace.setGraceUntil(NOW.plusSeconds(60));
        Subscription expiredGrace = subscription(SubscriptionStatus.GRACE);
        expiredGrace.setGraceUntil(NOW.minusSeconds(60));
        when(subscriptionRepository.findAll(ArgumentMatchersHelper.anySpec(), any(Sort.class)))
                .thenReturn(List.of(validGrace, expiredGrace));

        AdminSubscriptionListResponse graceList =
                service.listAdmin(0, 500, "grace", null, null, null);
        assertThat(graceList.size()).isEqualTo(100);
        assertThat(graceList.total()).isEqualTo(1);
        assertThat(graceList.items()).hasSize(1);
        assertThat(graceList.items().get(0).status()).isEqualTo("GRACE");

        AdminSubscriptionListResponse canceledList =
                service.listAdmin(0, 20, "CANCELED", null, null, null);
        assertThat(canceledList.total()).isEqualTo(1);
        assertThat(canceledList.items().get(0).status()).isEqualTo("CANCELED");
    }

    @Test
    void shouldRejectInvalidAdminListFilters() {
        assertThatThrownBy(() -> service.listAdmin(-1, 20, null, null, null, null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.listAdmin(0, 20, "BOGUS", null, null, null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.listAdmin(0, 20, null, "BOGUS", null, null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        assertThatThrownBy(() -> service.listAdmin(0, 20, null, null, "WEEKLY", null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
    }

    @Test
    void shouldListAdminWithoutUserEnrichmentWhenUsersFails() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        when(subscriptionRepository.findAll(ArgumentMatchersHelper.anySpec(), any(Sort.class)))
                .thenReturn(List.of(active));
        when(usersClient.findProfiles(anyCollection())).thenThrow(new RuntimeException("offline"));

        AdminSubscriptionListResponse response = service.listAdmin(0, 20, null, null, null, null);

        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).username()).isNull();
        assertThat(response.items().get(0).email()).isNull();
    }

    // ------------------------------------------------------------------
    // ADMIN: cancel / refund / resync
    // ------------------------------------------------------------------

    @Test
    void shouldCancelImmediatelyOnStripe() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        StripeSubscriptionState canceled = new StripeSubscriptionState(
                "sub_1", "cus_1", "canceled", "price_finances_monthly",
                null, null, false, null, Map.of());
        when(stripeGateway.cancelSubscription("sub_1")).thenReturn(canceled);

        AdminSubscriptionResponse response = service.cancelSubscription(active.getId(), false);

        verify(stripeGateway).cancelSubscription("sub_1");
        verify(subscriptionRepository).saveAndFlush(active);
        assertThat(active.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(active.isCancelAtPeriodEnd()).isFalse();
        assertThat(active.getGraceUntil()).isNull();
        assertThat(response.status()).isEqualTo("CANCELED");
    }

    @Test
    void shouldCancelAtPeriodEndOnStripe() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        StripeSubscriptionState scheduled = new StripeSubscriptionState(
                "sub_1", "cus_1", "active", "price_finances_monthly",
                NOW.minusSeconds(100), NOW.plusSeconds(3600), true, null, Map.of());
        when(stripeGateway.updateCancelAtPeriodEnd("sub_1", true)).thenReturn(scheduled);

        AdminSubscriptionResponse response = service.cancelSubscription(active.getId(), true);

        verify(stripeGateway).updateCancelAtPeriodEnd("sub_1", true);
        assertThat(active.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(active.isCancelAtPeriodEnd()).isTrue();
        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.cancelAtPeriodEnd()).isTrue();
    }

    @Test
    void shouldCancelPendingLocallyAndExpireCheckoutBestEffort() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId(null);
        pending.setStripeCheckoutSessionId("cs_pending");
        when(subscriptionRepository.findById(pending.getId())).thenReturn(Optional.of(pending));
        org.mockito.Mockito.doThrow(new RuntimeException("stripe down"))
                .when(stripeGateway).expireCheckoutSession("cs_pending");

        AdminSubscriptionResponse response = service.cancelSubscription(pending.getId(), true);

        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(pending.isCancelAtPeriodEnd()).isTrue();
        assertThat(response.status()).isEqualTo("CANCELED");
        verify(stripeGateway).expireCheckoutSession("cs_pending");
    }

    @Test
    void shouldRejectCancelAlreadyCanceledOrWithoutLink() {
        Subscription canceled = subscription(SubscriptionStatus.CANCELED);
        when(subscriptionRepository.findById(canceled.getId())).thenReturn(Optional.of(canceled));
        assertThatThrownBy(() -> service.cancelSubscription(canceled.getId(), false))
                .isInstanceOf(PaymentExceptions.ConflictException.class);

        Subscription activeWithoutLink = subscription(SubscriptionStatus.ACTIVE);
        activeWithoutLink.setStripeSubscriptionId(null);
        when(subscriptionRepository.findById(activeWithoutLink.getId()))
                .thenReturn(Optional.of(activeWithoutLink));
        assertThatThrownBy(() -> service.cancelSubscription(activeWithoutLink.getId(), false))
                .isInstanceOf(PaymentExceptions.ConflictException.class);
    }

    @Test
    void shouldRejectCancelMissingAtPeriodEndOrUnknownSubscription() {
        assertThatThrownBy(() -> service.cancelSubscription(UUID.randomUUID(), null))
                .isInstanceOf(PaymentExceptions.BadRequestException.class);
        UUID unknown = UUID.randomUUID();
        when(subscriptionRepository.findById(unknown)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.cancelSubscription(unknown, true))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
    }

    @Test
    void shouldRefundLatestPaidCharge() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        when(stripeGateway.refundLatestCharge("sub_1")).thenReturn(Optional.of(
                new StripeRefund("re_1", "ch_1", "pi_1", 2000L, "BRL", "succeeded")));

        AdminRefundResponse response = service.refundSubscription(active.getId());

        assertThat(response.refundId()).isEqualTo("re_1");
        assertThat(response.chargeId()).isEqualTo("ch_1");
        assertThat(response.paymentIntentId()).isEqualTo("pi_1");
        assertThat(response.amountCents()).isEqualTo(2000L);
        assertThat(response.currency()).isEqualTo("BRL");
        assertThat(response.status()).isEqualTo("succeeded");
    }

    @Test
    void shouldRejectRefundWithoutLinkOrPaidChargeOrSubscription() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        assertThatThrownBy(() -> service.refundSubscription(active.getId()))
                .isInstanceOf(PaymentExceptions.ConflictException.class);

        active.setStripeSubscriptionId("sub_1");
        when(stripeGateway.refundLatestCharge("sub_1")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.refundSubscription(active.getId()))
                .isInstanceOf(PaymentExceptions.ConflictException.class);

        UUID unknown = UUID.randomUUID();
        when(subscriptionRepository.findById(unknown)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.refundSubscription(unknown))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
    }

    @Test
    void shouldResyncSubscriptionFromStripe() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        StripeSubscriptionState activeState = new StripeSubscriptionState(
                "sub_1", "cus_1", "active", "price_finances_monthly",
                NOW.minusSeconds(3600), NOW.plusSeconds(7200), true, null, Map.of());
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(activeState);

        AdminSubscriptionResponse response = service.resyncSubscription(active.getId());

        verify(stripeGateway).retrieveSubscription("sub_1");
        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.currentPeriodEnd()).isEqualTo(NOW.plusSeconds(7200));
        assertThat(response.cancelAtPeriodEnd()).isTrue();
    }

    @Test
    void shouldRejectResyncWithoutLinkOrSubscription() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        when(subscriptionRepository.findById(active.getId())).thenReturn(Optional.of(active));
        assertThatThrownBy(() -> service.resyncSubscription(active.getId()))
                .isInstanceOf(PaymentExceptions.ConflictException.class);

        UUID unknown = UUID.randomUUID();
        when(subscriptionRepository.findById(unknown)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resyncSubscription(unknown))
                .isInstanceOf(PaymentExceptions.NotFoundException.class);
    }

    // ------------------------------------------------------------------
    // Webhook
    // ------------------------------------------------------------------

    private StripeWebhookEvent event(String id, String type, String subscriptionId,
                                     String customerId, String sessionId,
                                     String metaUser, String metaPlan, String metaCycle) {
        return new StripeWebhookEvent(id, type, null, null, null, null, null,
                subscriptionId, customerId, sessionId, metaUser, metaPlan, metaCycle);
    }

    @Test
    void shouldRouteSubscriptionWebhookEventsOnly() {
        assertThat(service.handlesEvent(event("e1", "checkout.session.completed", "sub_1", "cus_1",
                "cs_1", null, null, null))).isTrue();
        assertThat(service.handlesEvent(new StripeWebhookEvent(
                "e2", "checkout.session.completed", "plink_1", "paid", 100L, "brl", "complete")))
                .isFalse();
        assertThat(service.handlesEvent(new StripeWebhookEvent(
                "e3", "checkout.session.expired", "plink_1", null, null, null, "expired")))
                .isFalse();
        assertThat(service.handlesEvent(event("e4", "checkout.session.expired", null, null,
                "cs_1", null, null, null))).isTrue();
        assertThat(service.handlesEvent(event("e5", "customer.subscription.updated", "sub_1", null,
                null, null, null, null))).isTrue();
        assertThat(service.handlesEvent(event("e6", "customer.subscription.deleted", "sub_1", null,
                null, null, null, null))).isTrue();
        assertThat(service.handlesEvent(event("e7", "invoice.paid", "sub_1", null, null,
                null, null, null))).isTrue();
        assertThat(service.handlesEvent(event("e8", "invoice.payment_failed", "sub_1", null, null,
                null, null, null))).isTrue();
        assertThat(service.handlesEvent(event("e9", "payment_intent.created", "sub_1", null, null,
                null, null, null))).isFalse();
    }

    @Test
    void shouldLinkPendingSubscriptionOnCheckoutCompletedAndRefetchState() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId(null);
        pending.setStripeCheckoutSessionId("cs_1");
        pending.setStripeCustomerId("cus_1");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.empty());
        when(subscriptionRepository.findByStripeCheckoutSessionId("cs_1")).thenReturn(Optional.of(pending));
        StripeSubscriptionState activeState = new StripeSubscriptionState(
                "sub_1", "cus_1", "active", "price_finances_monthly",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, NOW.plusSeconds(500),
                Map.of("userId", userId.toString(), "planCode", "FINANCES", "cycle", "MONTHLY"));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(activeState);

        service.handleSubscriptionWebhook(event("evt_1", "checkout.session.completed", "sub_1",
                "cus_1", "cs_1", userId.toString(), "FINANCES", "MONTHLY"));

        verify(stripeGateway).retrieveSubscription("sub_1");
        verify(subscriptionRepository).saveAndFlush(pending);
        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(pending.getStripeSubscriptionId()).isEqualTo("sub_1");
        assertThat(pending.getStripeStatus()).isEqualTo("active");
        assertThat(pending.getCurrentPeriodEnd()).isEqualTo(NOW.plusSeconds(3000));
        assertThat(pending.getTrialEnd()).isEqualTo(NOW.plusSeconds(500));
    }

    @Test
    void shouldCreateSubscriptionFromMetadataWhenItArrivesBeforeCheckoutCompleted() {
        when(subscriptionRepository.findByStripeSubscriptionId("sub_2")).thenReturn(Optional.empty());
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of());
        StripeSubscriptionState trialing = new StripeSubscriptionState(
                "sub_2", "cus_2", "trialing", "price_all_yearly",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, NOW.plusSeconds(259200),
                Map.of("userId", userId.toString(), "planCode", "ALL", "cycle", "YEARLY"));
        when(stripeGateway.retrieveSubscription("sub_2")).thenReturn(trialing);

        service.handleSubscriptionWebhook(event("evt_2", "customer.subscription.created", "sub_2",
                "cus_2", null, null, null, null));

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).saveAndFlush(captor.capture());
        Subscription saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(userId);
        assertThat(saved.getPlanCode()).isEqualTo("ALL");
        assertThat(saved.getCycle()).isEqualTo(SubscriptionCycle.YEARLY);
        assertThat(saved.getStatus()).isEqualTo(SubscriptionStatus.TRIALING);
        assertThat(saved.getStripeSubscriptionId()).isEqualTo("sub_2");
        assertThat(saved.getStripeCustomerId()).isEqualTo("cus_2");
        assertThat(saved.getTrialEnd()).isEqualTo(NOW.plusSeconds(259200));
    }

    @Test
    void shouldReusePendingRowWhenSubscriptionEventArrivesFirst() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId(null);
        pending.setPlanCode("ALL");
        pending.setCycle(SubscriptionCycle.YEARLY);
        when(subscriptionRepository.findByStripeSubscriptionId("sub_3")).thenReturn(Optional.empty());
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId)).thenReturn(List.of(pending));
        StripeSubscriptionState active = new StripeSubscriptionState(
                "sub_3", "cus_3", "active", "price_all_yearly",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, null,
                Map.of("userId", userId.toString(), "planCode", "ALL", "cycle", "YEARLY"));
        when(stripeGateway.retrieveSubscription("sub_3")).thenReturn(active);

        service.handleSubscriptionWebhook(event("evt_3", "customer.subscription.created", "sub_3",
                "cus_3", null, null, "ALL", "YEARLY"));

        verify(subscriptionRepository).saveAndFlush(pending);
        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(pending.getStripeSubscriptionId()).isEqualTo("sub_3");
    }

    @Test
    void shouldCreateUsingCustomerMapAndPriceFallbackWithoutMetadata() {
        UUID mappedUser = UUID.randomUUID();
        StripeCustomer mapping = new StripeCustomer();
        mapping.setUserId(mappedUser);
        mapping.setStripeCustomerId("cus_known");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_4")).thenReturn(Optional.empty());
        when(stripeCustomerRepository.findByStripeCustomerId("cus_known")).thenReturn(Optional.of(mapping));
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(mappedUser)).thenReturn(List.of());
        StripeSubscriptionState state = new StripeSubscriptionState(
                "sub_4", "cus_known", "active", "price_all_monthly",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, null, Map.of());
        when(stripeGateway.retrieveSubscription("sub_4")).thenReturn(state);

        service.handleSubscriptionWebhook(event("evt_4", "customer.subscription.updated", "sub_4",
                "cus_known", null, null, null, null));

        ArgumentCaptor<Subscription> captor = ArgumentCaptor.forClass(Subscription.class);
        verify(subscriptionRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(mappedUser);
        assertThat(captor.getValue().getPlanCode()).isEqualTo("ALL");
        assertThat(captor.getValue().getCycle()).isEqualTo(SubscriptionCycle.MONTHLY);
    }

    @Test
    void shouldIgnoreSubscriptionEventWithoutResolvableUserOrPlan() {
        when(subscriptionRepository.findByStripeSubscriptionId("sub_5")).thenReturn(Optional.empty());
        StripeSubscriptionState unknownPrice = new StripeSubscriptionState(
                "sub_5", "cus_unknown", "active", "price_unknown",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, null, Map.of());
        when(stripeGateway.retrieveSubscription("sub_5")).thenReturn(unknownPrice);

        service.handleSubscriptionWebhook(event("evt_5", "customer.subscription.updated", "sub_5",
                "cus_unknown", null, null, null, null));
        verify(subscriptionRepository, never()).saveAndFlush(any());

        when(subscriptionRepository.findByStripeSubscriptionId("sub_6")).thenReturn(Optional.empty());
        when(stripeCustomerRepository.findByStripeCustomerId("cus_unknown")).thenReturn(Optional.empty());
        StripeSubscriptionState knownPriceNoUser = new StripeSubscriptionState(
                "sub_6", "cus_unknown", "active", "price_finances_monthly",
                NOW.minusSeconds(10), NOW.plusSeconds(3000), false, null, Map.of());
        when(stripeGateway.retrieveSubscription("sub_6")).thenReturn(knownPriceNoUser);

        service.handleSubscriptionWebhook(event("evt_6", "customer.subscription.updated", "sub_6",
                "cus_unknown", null, null, null, null));
        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldIgnoreEventsWithoutSubscriptionId() {
        service.handleSubscriptionWebhook(event("evt_7", "invoice.paid", null, null, null,
                null, null, null));
        service.handleSubscriptionWebhook(event("evt_8", "checkout.session.expired", null, null,
                null, null, null, null));

        verifyNoInteractions(stripeGateway);
        verify(subscriptionRepository, never()).saveAndFlush(any());
    }

    @Test
    void shouldMapPastDueIntoGraceWindow() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(active));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(state("sub_1", "past_due"));

        service.handleSubscriptionWebhook(event("evt_9", "invoice.payment_failed", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(active.getStatus()).isEqualTo(SubscriptionStatus.GRACE);
        assertThat(active.getGraceUntil()).isEqualTo(NOW.plusSeconds(86400));
        assertThat(active.getStripeStatus()).isEqualTo("past_due");
    }

    @Test
    void shouldPreserveGraceDeadlineOnRepeatedPastDue() {
        Subscription grace = subscription(SubscriptionStatus.GRACE);
        grace.setStripeSubscriptionId("sub_1");
        Instant originalDeadline = NOW.plusSeconds(3600);
        grace.setGraceUntil(originalDeadline);
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(grace));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(state("sub_1", "past_due"));

        service.handleSubscriptionWebhook(event("evt_10", "invoice.payment_failed", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(grace.getStatus()).isEqualTo(SubscriptionStatus.GRACE);
        assertThat(grace.getGraceUntil()).isEqualTo(originalDeadline);
    }

    @Test
    void shouldCancelWhenPastDueAfterGraceExpired() {
        Subscription grace = subscription(SubscriptionStatus.GRACE);
        grace.setStripeSubscriptionId("sub_1");
        Instant expired = NOW.minusSeconds(1);
        grace.setGraceUntil(expired);
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(grace));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(state("sub_1", "past_due"));

        service.handleSubscriptionWebhook(event("evt_11", "invoice.payment_failed", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(grace.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(grace.getGraceUntil()).isEqualTo(expired);
    }

    @Test
    void shouldCancelPastDueWhenGraceDaysIsZero() {
        SubscriptionService zeroGrace = newService(0);
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(active));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(state("sub_1", "past_due"));

        zeroGrace.handleSubscriptionWebhook(event("evt_12", "invoice.payment_failed", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(active.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(active.getGraceUntil()).isNull();
    }

    @Test
    void shouldActivateOnInvoicePaidAndClearGrace() {
        Subscription grace = subscription(SubscriptionStatus.GRACE);
        grace.setStripeSubscriptionId("sub_1");
        grace.setGraceUntil(NOW.plusSeconds(3600));
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(grace));
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(state("sub_1", "active"));

        service.handleSubscriptionWebhook(event("evt_13", "invoice.paid", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(grace.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(grace.getGraceUntil()).isNull();
    }

    @Test
    void shouldMapDeletedSubscriptionToCanceled() {
        Subscription active = subscription(SubscriptionStatus.ACTIVE);
        active.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(active));
        StripeSubscriptionState canceled = new StripeSubscriptionState(
                "sub_1", "cus_1", "canceled", "price_finances_monthly",
                NOW.minusSeconds(100), NOW.minusSeconds(1), false, null, Map.of());
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(canceled);

        service.handleSubscriptionWebhook(event("evt_14", "customer.subscription.deleted", "sub_1",
                "cus_1", null, null, null, null));

        assertThat(active.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        assertThat(active.getGraceUntil()).isNull();
    }

    @Test
    void shouldMapIncompleteAndUnpaidStates() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId("sub_1");
        when(subscriptionRepository.findByStripeSubscriptionId("sub_1")).thenReturn(Optional.of(pending));
        when(stripeGateway.retrieveSubscription("sub_1"))
                .thenReturn(state("sub_1", "incomplete"))
                .thenReturn(state("sub_1", "unpaid"));

        service.handleSubscriptionWebhook(event("evt_15", "customer.subscription.updated", "sub_1",
                "cus_1", null, null, null, null));
        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.PENDING);

        service.handleSubscriptionWebhook(event("evt_16", "customer.subscription.updated", "sub_1",
                "cus_1", null, null, null, null));
        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
    }

    @Test
    void shouldCancelPendingRowOnExpiredCheckoutWithoutRefetchingStripe() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId(null);
        pending.setStripeCheckoutSessionId("cs_expired");
        when(subscriptionRepository.findByStripeCheckoutSessionId("cs_expired"))
                .thenReturn(Optional.of(pending));

        service.handleSubscriptionWebhook(event("evt_17", "checkout.session.expired", null,
                null, "cs_expired", null, null, null));

        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        verify(subscriptionRepository).saveAndFlush(pending);
        verify(stripeGateway, never()).retrieveSubscription(anyString());
    }

    @Test
    void shouldExpirePendingEvenIfSubscriptionIdPresent() {
        Subscription pending = subscription(SubscriptionStatus.PENDING);
        pending.setStripeSubscriptionId(null);
        pending.setStripeCheckoutSessionId("cs_expired_2");
        when(subscriptionRepository.findByStripeCheckoutSessionId("cs_expired_2"))
                .thenReturn(Optional.of(pending));

        service.handleSubscriptionWebhook(event("evt_18", "checkout.session.expired", "sub_x",
                null, "cs_expired_2", null, null, null));

        assertThat(pending.getStatus()).isEqualTo(SubscriptionStatus.CANCELED);
        verify(stripeGateway, never()).retrieveSubscription(anyString());
    }

    @Test
    void shouldIgnoreExpiredCheckoutForUnknownSession() {
        when(subscriptionRepository.findByStripeCheckoutSessionId("cs_unknown"))
                .thenReturn(Optional.empty());

        service.handleSubscriptionWebhook(event("evt_19", "checkout.session.expired", null,
                null, "cs_unknown", null, null, null));

        verify(subscriptionRepository, never()).saveAndFlush(any());
        verifyNoInteractions(stripeGateway);
    }

    @Test
    void shouldThrowGatewayExceptionWhenStripeReturnsNullState() {
        StripeWebhookEvent event = event("evt_20", "invoice.paid", "sub_1",
                "cus_1", null, null, null, null);
        when(stripeGateway.retrieveSubscription("sub_1")).thenReturn(null);

        assertThatThrownBy(() -> service.handleSubscriptionWebhook(event))
                .isInstanceOf(PaymentExceptions.PaymentGatewayException.class);
    }

    // Helper para evitar conflito de genéricos do Mockito em Specification.
    private static final class ArgumentMatchersHelper {
        @SuppressWarnings("unchecked")
        static Specification<Subscription> anySpec() {
            return (Specification<Subscription>) org.mockito.ArgumentMatchers.any(Specification.class);
        }
    }
}
