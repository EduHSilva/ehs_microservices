package com.edu.silva.budgets.infra.plan;

import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.common.entitlements.AppEntitlement;
import com.edu.silva.common.entitlements.Entitlements;
import com.edu.silva.common.entitlements.EntitlementsClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BudgetsPlanGateTest {

    @Mock
    private EntitlementsClient entitlementsClient;

    private BudgetsPlanGate gate;
    private UUID userId;

    @BeforeEach
    void setUp() {
        gate = new BudgetsPlanGate(entitlementsClient);
        userId = UUID.randomUUID();
        UserContext.setUser(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Entitlements budgetsEntitlement(boolean featureEnabled) {
        return new Entitlements(userId, Map.of(
                Entitlements.APP_BUDGETS,
                new AppEntitlement(
                        featureEnabled ? AppEntitlement.PLAN_PAY : AppEntitlement.PLAN_FREE,
                        Map.of("financesIntegration", featureEnabled),
                        Map.of())));
    }

    @Test
    void shouldAllowAdminWithoutCallingEntitlements() {
        UserContext.setRoles("ADMIN");

        assertThat(gate.isFinancesIntegrationAllowed(userId)).isTrue();
        gate.requireFinancesIntegration(userId);
        verifyNoInteractions(entitlementsClient);
    }

    @Test
    void shouldAllowPaidBudgetsWithFeature() {
        when(entitlementsClient.getEntitlements(userId)).thenReturn(budgetsEntitlement(true));

        assertThat(gate.isFinancesIntegrationAllowed(userId)).isTrue();
        gate.requireFinancesIntegration(userId);
    }

    @Test
    void shouldBlockFreeBudgetsAndThrowPlanLimit() {
        when(entitlementsClient.getEntitlements(userId)).thenReturn(budgetsEntitlement(false));

        assertThat(gate.isFinancesIntegrationAllowed(userId)).isFalse();
        assertThatThrownBy(() -> gate.requireFinancesIntegration(userId))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class)
                .satisfies(ex -> {
                    CustomExceptions.PlanLimitExceededException limit =
                            (CustomExceptions.PlanLimitExceededException) ex;
                    assertThat(limit.getFeature())
                            .isEqualTo(BudgetsPlanGate.FEATURE_FINANCES_INTEGRATION);
                    assertThat(limit.getLimit()).isZero();
                    assertThat(limit.getCurrent()).isNull();
                });
    }

    @Test
    void shouldFallbackToFreeWhenEntitlementsUnavailable() {
        when(entitlementsClient.getEntitlements(userId)).thenReturn(null);

        assertThat(gate.isFinancesIntegrationAllowed(userId)).isFalse();
    }
}
