package com.edu.silva.payments.services;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.AppEntitlement;
import com.edu.silva.payments.domain.dtos.EntitlementsResponse;
import com.edu.silva.payments.domain.entities.Plan;
import com.edu.silva.payments.domain.entities.Subscription;
import com.edu.silva.payments.domain.enums.SubscriptionCycle;
import com.edu.silva.payments.domain.enums.SubscriptionStatus;
import com.edu.silva.payments.repositories.PlanRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntitlementServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");

    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private PlanRepository planRepository;
    @Mock
    private UsersClient usersClient;

    private EntitlementService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new EntitlementService(subscriptionRepository, planRepository, usersClient, clock);
        userId = UUID.randomUUID();

        lenient().when(planRepository.findAll()).thenReturn(List.of(
                plan("FINANCES", "FINANCES"),
                plan("BUDGETS", "FINANCES,BUDGETS"),
                plan("ALL", "FINANCES,BUDGETS,FITNESS")
        ));
    }

    private Plan plan(String code, String apps) {
        Plan plan = new Plan();
        plan.setCode(code);
        plan.setName(code);
        plan.setEntitledApps(apps);
        return plan;
    }

    private Subscription subscription(String planCode, SubscriptionStatus status) {
        Subscription subscription = new Subscription();
        subscription.setUserId(userId);
        subscription.setPlanCode(planCode);
        subscription.setCycle(SubscriptionCycle.MONTHLY);
        subscription.setStatus(status);
        subscription.setCreatedDate(NOW.minusSeconds(3600));
        return subscription;
    }

    private void subscriptions(Subscription... values) {
        when(subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId))
                .thenReturn(List.of(values));
    }

    @Test
    void shouldReturnFreeEntitlementsWithoutActiveSubscription() {
        subscriptions();

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps).containsOnlyKeys("FINANCES", "BUDGETS", "FITNESS");
        assertThat(apps).doesNotContainKey("STUDY");

        AppEntitlement finances = apps.get("FINANCES");
        assertThat(finances.plan()).isEqualTo("FREE");
        assertThat(finances.features())
                .containsEntry("memberInvites", false)
                .containsEntry("transfers", false)
                .containsEntry("statementImport", false)
                .containsEntry("unlimitedAccounts", false)
                .containsEntry("unlimitedCards", false)
                .hasSize(5);
        assertThat(finances.limits())
                .containsEntry("accountsPf", 1)
                .containsEntry("accountsPj", 1)
                .containsEntry("cardsPerAccount", 1)
                .hasSize(3);

        AppEntitlement budgets = apps.get("BUDGETS");
        assertThat(budgets.plan()).isEqualTo("FREE");
        assertThat(budgets.features())
                .containsEntry("financesIntegration", false)
                .containsEntry("customPdf", false)
                .hasSize(2);
        assertThat(budgets.limits()).isEmpty();

        AppEntitlement fitness = apps.get("FITNESS");
        assertThat(fitness.plan()).isEqualTo("FREE");
        assertThat(fitness.features())
                .containsEntry("unlimitedStudents", false)
                .containsEntry("unlimitedLibrary", false)
                .hasSize(2);
        assertThat(fitness.limits())
                .containsEntry("activeStudents", 10)
                .containsEntry("workoutTemplates", 5)
                .containsEntry("mealTemplates", 5)
                .hasSize(3);
    }

    @Test
    void shouldGrantOnlyFinancesForFinancesPlan() {
        subscriptions(subscription("FINANCES", SubscriptionStatus.ACTIVE));

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.get("FINANCES").plan()).isEqualTo("PAY");
        assertThat(apps.get("FINANCES").features().values()).allMatch(Boolean.TRUE::equals);
        assertThat(apps.get("FINANCES").limits())
                .containsEntry("accountsPf", null)
                .containsEntry("accountsPj", null)
                .containsEntry("cardsPerAccount", null);
        assertThat(apps.get("BUDGETS").plan()).isEqualTo("FREE");
        assertThat(apps.get("FITNESS").plan()).isEqualTo("FREE");
    }

    @Test
    void shouldGrantComboWhenBudgetsPlanIsActive() {
        subscriptions(subscription("BUDGETS", SubscriptionStatus.ACTIVE));

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.get("FINANCES").plan()).isEqualTo("PAY");
        assertThat(apps.get("BUDGETS").plan()).isEqualTo("PAY");
        assertThat(apps.get("BUDGETS").limits()).isEmpty();
        assertThat(apps.get("FITNESS").plan()).isEqualTo("FREE");
    }

    @Test
    void shouldGrantAllCoveredAppsForAllPlanButNotStudy() {
        subscriptions(subscription("ALL", SubscriptionStatus.TRIALING));

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps).containsOnlyKeys("FINANCES", "BUDGETS", "FITNESS");
        assertThat(apps.values()).allMatch(app -> "PAY".equals(app.plan()));
        assertThat(apps.get("FITNESS").limits())
                .containsEntry("activeStudents", null)
                .containsEntry("workoutTemplates", null)
                .containsEntry("mealTemplates", null);
    }

    @Test
    void shouldGrantUnionOfEntitledPlans() {
        subscriptions(
                subscription("FINANCES", SubscriptionStatus.ACTIVE),
                subscription("ALL", SubscriptionStatus.TRIALING)
        );

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "PAY".equals(app.plan()));
    }

    @Test
    void shouldGrantAllPaidAppsForAdminWithoutSubscription() {
        Map<String, AppEntitlement> apps = service.computeForUser(userId, true);

        assertThat(apps).containsOnlyKeys("FINANCES", "BUDGETS", "FITNESS");
        assertThat(apps.values()).allMatch(app -> "PAY".equals(app.plan()));
        assertThat(apps.get("FINANCES").features().values()).allMatch(Boolean.TRUE::equals);
    }

    @Test
    void shouldKeepEntitlementsDuringUnexpiredGrace() {
        Subscription grace = subscription("ALL", SubscriptionStatus.GRACE);
        grace.setGraceUntil(NOW.plusSeconds(60));
        subscriptions(grace);

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "PAY".equals(app.plan()));
    }

    @Test
    void shouldRevokeEntitlementsWhenGraceExpired() {
        Subscription grace = subscription("ALL", SubscriptionStatus.GRACE);
        grace.setGraceUntil(NOW.minusSeconds(1));
        subscriptions(grace);

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "FREE".equals(app.plan()));
    }

    @Test
    void shouldRevokeEntitlementsWhenGraceHasNoDeadline() {
        subscriptions(subscription("ALL", SubscriptionStatus.GRACE));

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "FREE".equals(app.plan()));
    }

    @Test
    void shouldRevokeWhenPendingOrCanceled() {
        subscriptions(
                subscription("ALL", SubscriptionStatus.PENDING),
                subscription("FINANCES", SubscriptionStatus.CANCELED)
        );

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "FREE".equals(app.plan()));
    }

    @Test
    void shouldRevokeWhenCancelAtPeriodEndAndPeriodEnded() {
        Subscription active = subscription("ALL", SubscriptionStatus.ACTIVE);
        active.setCancelAtPeriodEnd(true);
        active.setCurrentPeriodEnd(NOW.minusSeconds(1));
        subscriptions(active);

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "FREE".equals(app.plan()));
    }

    @Test
    void shouldKeepEntitlementsWhenCancelAtPeriodEndButPeriodNotEnded() {
        Subscription active = subscription("ALL", SubscriptionStatus.ACTIVE);
        active.setCancelAtPeriodEnd(true);
        active.setCurrentPeriodEnd(NOW.plusSeconds(3600));
        subscriptions(active);

        Map<String, AppEntitlement> apps = service.computeForUser(userId, false);

        assertThat(apps.values()).allMatch(app -> "PAY".equals(app.plan()));
    }

    @Test
    void shouldUseUsersAdminRoleOnInternalEntitlements() {
        when(usersClient.findProfiles(anyCollection())).thenReturn(Map.of(
                userId, new UserProfile(userId, "admin", "admin@example.com", List.of("ADMIN"), "ACTIVE")));

        EntitlementsResponse response = service.getEntitlements(userId);

        assertThat(response.userId()).isEqualTo(userId);
        assertThat(response.apps()).containsOnlyKeys("FINANCES", "BUDGETS", "FITNESS");
        assertThat(response.apps().values()).allMatch(app -> "PAY".equals(app.plan()));
    }

    @Test
    void shouldFallbackToLocalSubscriptionsWhenUsersUnavailable() {
        subscriptions(subscription("BUDGETS", SubscriptionStatus.ACTIVE));
        when(usersClient.findProfiles(anyCollection()))
                .thenThrow(new RuntimeException("users offline"));

        EntitlementsResponse response = service.getEntitlements(userId);

        assertThat(response.apps().get("FINANCES").plan()).isEqualTo("PAY");
        assertThat(response.apps().get("BUDGETS").plan()).isEqualTo("PAY");
        assertThat(response.apps().get("FITNESS").plan()).isEqualTo("FREE");
    }
}
