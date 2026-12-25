package com.silva.edu.finances.infra.plan;

import com.edu.silva.common.entitlements.AppEntitlement;
import com.edu.silva.common.entitlements.Entitlements;
import com.edu.silva.common.entitlements.EntitlementsClient;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinancesPlanGateTest {

    @Mock
    private EntitlementsClient entitlementsClient;

    private FinancesPlanGate gate;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        gate = new FinancesPlanGate(entitlementsClient);
        UserContext.setUser(userId);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Entitlements paid() {
        Map<String, Integer> limits = new HashMap<>();
        limits.put(FinancesPlanGate.LIMIT_ACCOUNTS_PF, null);
        limits.put(FinancesPlanGate.LIMIT_ACCOUNTS_PJ, null);
        limits.put(FinancesPlanGate.LIMIT_CARDS_PER_ACCOUNT, null);
        AppEntitlement finances = new AppEntitlement(AppEntitlement.PLAN_PAY, Map.of(
                FinancesPlanGate.FEATURE_MEMBER_INVITES, true,
                FinancesPlanGate.FEATURE_TRANSFERS, true,
                FinancesPlanGate.FEATURE_STATEMENT_IMPORT, true,
                FinancesPlanGate.FEATURE_UNLIMITED_ACCOUNTS, true,
                FinancesPlanGate.FEATURE_UNLIMITED_CARDS, true
        ), limits);
        return new Entitlements(userId, Map.of(Entitlements.APP_FINANCES, finances));
    }

    private void stubFree() {
        when(entitlementsClient.getEntitlements(userId)).thenReturn(Entitlements.free(userId));
    }

    @Test
    void freePlanAllowsFirstAccountOfEachType() {
        stubFree();

        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PF, 0)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PJ, 0)).doesNotThrowAnyException();
    }

    @Test
    void freePlanBlocksSecondPfAccountWithExactContract() {
        stubFree();

        assertThatThrownBy(() -> gate.requireAccountCreation(userId, FinancialAccountType.PF, 1))
                .isInstanceOfSatisfying(CustomExceptions.PlanLimitExceededException.class, ex -> {
                    assertThat(ex.getFeature()).isEqualTo("accountsPf");
                    assertThat(ex.getLimit()).isEqualTo(1);
                    assertThat(ex.getCurrent()).isEqualTo(1L);
                    assertThat(ex.getMessage()).contains("1 conta PF").contains("plano");
                });
        verify(entitlementsClient).getEntitlements(userId);
    }

    @Test
    void freePlanBlocksSecondPjAccountWithExactContract() {
        stubFree();

        assertThatThrownBy(() -> gate.requireAccountCreation(userId, FinancialAccountType.PJ, 2))
                .isInstanceOfSatisfying(CustomExceptions.PlanLimitExceededException.class, ex -> {
                    assertThat(ex.getFeature()).isEqualTo("accountsPj");
                    assertThat(ex.getLimit()).isEqualTo(1);
                    assertThat(ex.getCurrent()).isEqualTo(2L);
                    assertThat(ex.getMessage()).contains("1 conta PJ");
                });
    }

    @Test
    void freePlanBlocksSecondActiveCardWithExactContract() {
        stubFree();

        assertThatThrownBy(() -> gate.requireCardCreation(userId, 1))
                .isInstanceOfSatisfying(CustomExceptions.PlanLimitExceededException.class, ex -> {
                    assertThat(ex.getFeature()).isEqualTo("cardsPerAccount");
                    assertThat(ex.getLimit()).isEqualTo(1);
                    assertThat(ex.getCurrent()).isEqualTo(1L);
                    assertThat(ex.getMessage()).contains("1 cartão ativo por conta");
                });
    }

    @Test
    void freePlanBlocksBooleanFeaturesWithLimitZeroAndNullCurrent() {
        stubFree();

        assertBooleanBlocked(() -> gate.requireMemberInvite(userId), "memberInvites");
        assertBooleanBlocked(() -> gate.requireTransfer(userId), "transfers");
        assertBooleanBlocked(() -> gate.requireStatementImport(userId), "statementImport");
    }

    private void assertBooleanBlocked(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, String feature) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(CustomExceptions.PlanLimitExceededException.class, ex -> {
                    assertThat(ex.getFeature()).isEqualTo(feature);
                    assertThat(ex.getLimit()).isZero();
                    assertThat(ex.getCurrent()).isNull();
                    assertThat(ex.getMessage()).isNotBlank().contains("plano pago");
                });
    }

    @Test
    void paidPlanAllowsEverythingAboveFreeLimits() {
        when(entitlementsClient.getEntitlements(userId)).thenReturn(paid());

        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PF, 99)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PJ, 99)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireCardCreation(userId, 99)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireMemberInvite(userId)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireTransfer(userId)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireStatementImport(userId)).doesNotThrowAnyException();
    }

    @Test
    void unlimitedFeatureAllowsEvenIfFiniteLimitIsPresent() {
        AppEntitlement finances = new AppEntitlement("PAY",
                Map.of(FinancesPlanGate.FEATURE_UNLIMITED_ACCOUNTS, true),
                Map.of(FinancesPlanGate.LIMIT_ACCOUNTS_PF, 1));
        when(entitlementsClient.getEntitlements(userId))
                .thenReturn(new Entitlements(userId, Map.of(Entitlements.APP_FINANCES, finances)));

        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PF, 5))
                .doesNotThrowAnyException();
    }

    @Test
    void booleanFeatureRemainsBlockedWhenPlanDoesNotGrantIt() {
        AppEntitlement finances = new AppEntitlement("PAY",
                Map.of("transfers", false), Map.of());
        when(entitlementsClient.getEntitlements(userId))
                .thenReturn(new Entitlements(userId, Map.of(Entitlements.APP_FINANCES, finances)));

        assertBooleanBlocked(() -> gate.requireTransfer(userId), "transfers");
    }

    @Test
    void adminBypassesAllGatesWithoutCallingEntitlementsClient() {
        UserContext.setRoles("FINANCES, ADMIN");

        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PF, 10)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireAccountCreation(userId, FinancialAccountType.PJ, 10)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireCardCreation(userId, 10)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireMemberInvite(userId)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireTransfer(userId)).doesNotThrowAnyException();
        assertThatCode(() -> gate.requireStatementImport(userId)).doesNotThrowAnyException();

        verifyNoInteractions(entitlementsClient);
    }

    @Test
    void missingClientOrNullEntitlementsFallsBackToFree() {
        UserContext.clear();
        UserContext.setUser(userId);
        FinancesPlanGate nullClientGate = new FinancesPlanGate(null);

        assertThatThrownBy(() -> nullClientGate.requireTransfer(userId))
                .isInstanceOfSatisfying(CustomExceptions.PlanLimitExceededException.class, ex -> {
                    assertThat(ex.getFeature()).isEqualTo("transfers");
                    assertThat(ex.getLimit()).isZero();
                    assertThat(ex.getCurrent()).isNull();
                });

        when(entitlementsClient.getEntitlements(userId)).thenReturn(null);
        assertThatThrownBy(() -> gate.requireStatementImport(userId))
                .isInstanceOf(CustomExceptions.PlanLimitExceededException.class);
        verify(entitlementsClient).getEntitlements(userId);
    }
}
