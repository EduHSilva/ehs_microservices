package com.silva.edu.finances.infra.plan;

import com.edu.silva.common.entitlements.AppEntitlement;
import com.edu.silva.common.entitlements.Entitlements;
import com.edu.silva.common.entitlements.EntitlementsClient;
import com.silva.edu.finances.domain.enums.FinancialAccountType;
import com.silva.edu.finances.infra.config.UserContext;
import com.silva.edu.finances.infra.exceptions.CustomExceptions;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.function.IntFunction;

/**
 * Ponto unico de aplicacao dos gates de assinatura do Financas. O plano
 * considerado e sempre {@link Entitlements#APP_FINANCES}; ADMIN (role vinda do
 * gateway em {@code X-User-Roles}) passa sem consultar o {@code payments}.
 * Falhas/ausencia do payments chegam aqui como FREE pelo cliente do common, que
 * bloqueia apenas as acoes pagas e nunca leitura/edicao/exclusao.
 */
@Component
public class FinancesPlanGate {

    public static final String FEATURE_MEMBER_INVITES = "memberInvites";
    public static final String FEATURE_TRANSFERS = "transfers";
    public static final String FEATURE_STATEMENT_IMPORT = "statementImport";
    public static final String FEATURE_UNLIMITED_ACCOUNTS = "unlimitedAccounts";
    public static final String FEATURE_UNLIMITED_CARDS = "unlimitedCards";
    public static final String LIMIT_ACCOUNTS_PF = "accountsPf";
    public static final String LIMIT_ACCOUNTS_PJ = "accountsPj";
    public static final String LIMIT_CARDS_PER_ACCOUNT = "cardsPerAccount";

    private final EntitlementsClient entitlementsClient;

    public FinancesPlanGate(EntitlementsClient entitlementsClient) {
        this.entitlementsClient = entitlementsClient;
    }

    /** Free: 1 conta PF + 1 conta PJ por dono; plano pago: ilimitado. */
    public void requireAccountCreation(UUID ownerId, FinancialAccountType type, long currentOwnedAccounts) {
        if (UserContext.isAdmin()) {
            return;
        }
        boolean pj = type == FinancialAccountType.PJ;
        String feature = pj ? LIMIT_ACCOUNTS_PJ : LIMIT_ACCOUNTS_PF;
        String kind = pj ? "PJ" : "PF";
        requireFiniteLimit(ownerId, feature, FEATURE_UNLIMITED_ACCOUNTS, currentOwnedAccounts,
                limit -> "Seu plano atual permite no máximo " + limit
                        + (limit == 1 ? " conta " : " contas ") + kind
                        + ". Faça upgrade para criar mais contas.");
    }

    /** Free: 1 cartao ACTIVE por conta (plano do dono da conta). */
    public void requireCardCreation(UUID accountOwnerId, long currentActiveCards) {
        if (UserContext.isAdmin()) {
            return;
        }
        requireFiniteLimit(accountOwnerId, LIMIT_CARDS_PER_ACCOUNT, FEATURE_UNLIMITED_CARDS,
                currentActiveCards, limit -> "Seu plano atual permite no máximo " + limit
                        + (limit == 1 ? " cartão ativo por conta." : " cartões ativos por conta.")
                        + " Faça upgrade para criar mais cartões.");
    }

    /** Free: sem convite de membros (plano do dono da conta; resend tambem e bloqueado). */
    public void requireMemberInvite(UUID accountOwnerId) {
        requireBooleanFeature(accountOwnerId, FEATURE_MEMBER_INVITES,
                "Convidar membros para compartilhar contas está disponível apenas no plano pago.");
    }

    /** Free: sem transferencia entre contas (plano do dono da conta de origem). */
    public void requireTransfer(UUID fromAccountOwnerId) {
        requireBooleanFeature(fromAccountOwnerId, FEATURE_TRANSFERS,
                "Transferências entre contas estão disponíveis apenas no plano pago.");
    }

    /** Free: sem importacao de extrato (preview/confirm; plano do dono da conta). */
    public void requireStatementImport(UUID accountOwnerId) {
        requireBooleanFeature(accountOwnerId, FEATURE_STATEMENT_IMPORT,
                "A importação de extratos está disponível apenas no plano pago.");
    }

    private void requireBooleanFeature(UUID userId, String feature, String message) {
        if (UserContext.isAdmin()) {
            return;
        }
        AppEntitlement finances = financesFor(userId);
        if (!finances.hasFeature(feature)) {
            // Features booleanas: limit=0, current=null (sem contador).
            throw new CustomExceptions.PlanLimitExceededException(feature, 0, null, message);
        }
    }

    private void requireFiniteLimit(UUID userId, String limitName, String unlimitedFeature,
                                    long current, IntFunction<String> messageFactory) {
        AppEntitlement finances = financesFor(userId);
        if (finances.hasFeature(unlimitedFeature)) {
            return;
        }
        Integer limit = finances.limit(limitName);
        if (limit == null) {
            return;
        }
        if (current >= limit) {
            throw new CustomExceptions.PlanLimitExceededException(limitName, limit, current,
                    messageFactory.apply(limit));
        }
    }

    private AppEntitlement financesFor(UUID userId) {
        Entitlements entitlements = entitlementsClient == null ? null : entitlementsClient.getEntitlements(userId);
        if (entitlements == null) {
            return Entitlements.freeApp(Entitlements.APP_FINANCES);
        }
        AppEntitlement finances = entitlements.app(Entitlements.APP_FINANCES);
        return finances == null ? Entitlements.freeApp(Entitlements.APP_FINANCES) : finances;
    }
}
