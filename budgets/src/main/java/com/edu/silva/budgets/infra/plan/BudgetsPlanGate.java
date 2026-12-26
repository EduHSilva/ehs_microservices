package com.edu.silva.budgets.infra.plan;

import com.edu.silva.budgets.infra.config.UserContext;
import com.edu.silva.budgets.infra.exceptions.CustomExceptions;
import com.edu.silva.common.entitlements.AppEntitlement;
import com.edu.silva.common.entitlements.Entitlements;
import com.edu.silva.common.entitlements.EntitlementsClient;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Gate de assinatura do Orcamentos. A integracao com Financas exige a feature
 * {@code financesIntegration} do app BUDGETS; ADMIN passa sem consultar o payments.
 */
@Component
public class BudgetsPlanGate {

    public static final String FEATURE_FINANCES_INTEGRATION = "financesIntegration";

    private final EntitlementsClient entitlementsClient;

    public BudgetsPlanGate(EntitlementsClient entitlementsClient) {
        this.entitlementsClient = entitlementsClient;
    }

    public boolean isFinancesIntegrationAllowed(UUID userId) {
        if (UserContext.isAdmin()) {
            return true;
        }
        return budgetsFor(userId).hasFeature(FEATURE_FINANCES_INTEGRATION);
    }

    public void requireFinancesIntegration(UUID userId) {
        if (isFinancesIntegrationAllowed(userId)) {
            return;
        }
        throw new CustomExceptions.PlanLimitExceededException(
                FEATURE_FINANCES_INTEGRATION, 0, null,
                "A integração com o Finanças está disponível apenas no plano pago de Orçamentos.");
    }

    private AppEntitlement budgetsFor(UUID userId) {
        Entitlements entitlements = entitlementsClient == null ? null : entitlementsClient.getEntitlements(userId);
        if (entitlements == null) {
            return Entitlements.freeApp(Entitlements.APP_BUDGETS);
        }
        AppEntitlement budgets = entitlements.app(Entitlements.APP_BUDGETS);
        return budgets == null ? Entitlements.freeApp(Entitlements.APP_BUDGETS) : budgets;
    }
}
