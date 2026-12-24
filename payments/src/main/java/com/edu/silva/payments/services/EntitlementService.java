package com.edu.silva.payments.services;

import com.edu.silva.payments.client.UserProfile;
import com.edu.silva.payments.client.UsersClient;
import com.edu.silva.payments.domain.dtos.AppEntitlement;
import com.edu.silva.payments.domain.dtos.EntitlementsResponse;
import com.edu.silva.payments.domain.entities.Plan;
import com.edu.silva.payments.domain.entities.Subscription;
import com.edu.silva.payments.domain.enums.EntitlementApp;
import com.edu.silva.payments.domain.enums.PlanCode;
import com.edu.silva.payments.domain.enums.SubscriptionStatus;
import com.edu.silva.payments.repositories.PlanRepository;
import com.edu.silva.payments.repositories.SubscriptionRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Calcula os entitlements por app a partir das assinaturas locais. Regras:
 * <ul>
 *   <li>App não coberto por assinatura (STUDY) não é exposto.</li>
 *   <li>ADMIN recebe todos os apps cobertos em PAY, sem precisar de assinatura.</li>
 *   <li>Assinaturas efetivamente elegíveis (TRIALING, ACTIVE, GRACE) concedem
 *       os apps listados em {@code plans.entitled_apps}; havendo mais de uma,
 *       vale a união.</li>
 *   <li>Sem assinatura elegível o app fica no plano FREE.</li>
 * </ul>
 */
@Service
public class EntitlementService {

    private static final Map<EntitlementApp, AppEntitlement> FREE_BY_APP = buildFree();
    private static final Map<EntitlementApp, AppEntitlement> PAY_BY_APP = buildPay();

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final UsersClient usersClient;
    private final Clock clock;

    public EntitlementService(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            UsersClient usersClient,
            Clock clock
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.usersClient = usersClient;
        this.clock = clock;
    }

    /**
     * Entitlements para a rota interna. Consulta o perfil em {@code users} de
     * forma best-effort para detectar ADMIN; se o serviço falhar, trata como
     * usuário comum (não bloqueia a decisão por assinatura local).
     */
    public EntitlementsResponse getEntitlements(UUID userId) {
        boolean admin = isAdminBestEffort(userId);
        return new EntitlementsResponse(userId, computeForUser(userId, admin));
    }

    public Map<String, AppEntitlement> computeForUser(UUID userId, boolean admin) {
        if (admin) {
            return appMap(EnumSet.allOf(EntitlementApp.class));
        }
        Instant now = clock.instant();
        List<Subscription> subscriptions = userId == null
                ? List.of()
                : subscriptionRepository.findByUserIdOrderByCreatedDateDesc(userId);
        Set<EntitlementApp> granted = EnumSet.noneOf(EntitlementApp.class);
        for (Subscription subscription : subscriptions) {
            if (!isEntitled(subscription, now)) {
                continue;
            }
            PlanCode planCode = PlanCode.parse(subscription.getPlanCode());
            if (planCode == null) {
                continue;
            }
            granted.addAll(appsForPlan(planCode));
        }
        return appMap(granted);
    }

    public Map<String, AppEntitlement> freeApps() {
        return appMap(EnumSet.noneOf(EntitlementApp.class));
    }

    public Map<String, AppEntitlement> allPayApps() {
        return appMap(EnumSet.allOf(EntitlementApp.class));
    }

    public Set<EntitlementApp> appsForPlan(PlanCode planCode) {
        Set<EntitlementApp> apps = EnumSet.noneOf(EntitlementApp.class);
        if (planCode == null) {
            return apps;
        }
        Map<String, Plan> plansByCode = plansByCode();
        Plan plan = plansByCode.get(planCode.name());
        if (plan == null || plan.getEntitledApps() == null || plan.getEntitledApps().isBlank()) {
            return fallbackApps(planCode);
        }
        for (String token : plan.getEntitledApps().split(",")) {
            String trimmed = token.trim().toUpperCase(Locale.ROOT);
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                EntitlementApp app = EntitlementApp.valueOf(trimmed);
                apps.add(app);
            } catch (IllegalArgumentException ignored) {
                // App desconhecido no catálogo é ignorado (ex.: STUDY nunca é concedido aqui).
            }
        }
        return apps;
    }

    public static boolean isEntitled(Subscription subscription, Instant now) {
        if (subscription == null) {
            return false;
        }
        SubscriptionStatus effective = effectiveStatus(subscription, now);
        return effective == SubscriptionStatus.TRIALING
                || effective == SubscriptionStatus.ACTIVE
                || effective == SubscriptionStatus.GRACE;
    }

    /**
     * Status efetivo considerando a janela de graça e o cancelamento agendado
     * para o fim do período. Não altera a entidade.
     */
    public static SubscriptionStatus effectiveStatus(Subscription subscription, Instant now) {
        if (subscription == null || subscription.getStatus() == null) {
            return SubscriptionStatus.CANCELED;
        }
        Instant reference = now == null ? Instant.now() : now;
        SubscriptionStatus status = subscription.getStatus();
        if (status == SubscriptionStatus.GRACE) {
            Instant graceUntil = subscription.getGraceUntil();
            if (graceUntil == null || !graceUntil.isAfter(reference)) {
                return SubscriptionStatus.CANCELED;
            }
            return SubscriptionStatus.GRACE;
        }
        if (status == SubscriptionStatus.TRIALING || status == SubscriptionStatus.ACTIVE) {
            if (subscription.isCancelAtPeriodEnd()
                    && subscription.getCurrentPeriodEnd() != null
                    && !subscription.getCurrentPeriodEnd().isAfter(reference)) {
                return SubscriptionStatus.CANCELED;
            }
            return status;
        }
        return status;
    }

    private boolean isAdminBestEffort(UUID userId) {
        if (userId == null) {
            return false;
        }
        try {
            Map<UUID, UserProfile> profiles = usersClient.findProfiles(List.of(userId));
            UserProfile profile = profiles.get(userId);
            if (profile == null || profile.roles() == null) {
                return false;
            }
            return profile.roles().stream().anyMatch(role -> "ADMIN".equalsIgnoreCase(role));
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private Map<String, Plan> plansByCode() {
        Map<String, Plan> map = new HashMap<>();
        for (Plan plan : planRepository.findAll()) {
            if (plan.getCode() != null) {
                map.put(plan.getCode().toUpperCase(Locale.ROOT), plan);
            }
        }
        return map;
    }

    private Set<EntitlementApp> fallbackApps(PlanCode planCode) {
        return switch (planCode) {
            case FINANCES -> EnumSet.of(EntitlementApp.FINANCES);
            case BUDGETS -> EnumSet.of(EntitlementApp.FINANCES, EntitlementApp.BUDGETS);
            case FITNESS -> EnumSet.of(EntitlementApp.FITNESS);
            case ALL -> EnumSet.allOf(EntitlementApp.class);
        };
    }

    private static Map<String, AppEntitlement> appMap(Set<EntitlementApp> paidApps) {
        Map<String, AppEntitlement> result = new LinkedHashMap<>();
        for (EntitlementApp app : EntitlementApp.values()) {
            AppEntitlement entitlement = paidApps.contains(app) ? PAY_BY_APP.get(app) : FREE_BY_APP.get(app);
            result.put(app.name(), entitlement);
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<EntitlementApp, AppEntitlement> buildFree() {
        Map<EntitlementApp, AppEntitlement> map = new EnumMap<>(EntitlementApp.class);

        map.put(EntitlementApp.FINANCES, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                features(
                        "memberInvites", false,
                        "transfers", false,
                        "statementImport", false,
                        "unlimitedAccounts", false,
                        "unlimitedCards", false
                ),
                limits(
                        "accountsPf", 1,
                        "accountsPj", 1,
                        "cardsPerAccount", 1
                )
        ));

        map.put(EntitlementApp.BUDGETS, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                features(
                        "financesIntegration", false,
                        "customPdf", false
                ),
                Collections.emptyMap()
        ));

        map.put(EntitlementApp.FITNESS, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                features(
                        "unlimitedStudents", false,
                        "unlimitedLibrary", false
                ),
                limits(
                        "activeStudents", 10,
                        "workoutTemplates", 5,
                        "mealTemplates", 5
                )
        ));

        return Collections.unmodifiableMap(map);
    }

    private static Map<EntitlementApp, AppEntitlement> buildPay() {
        Map<EntitlementApp, AppEntitlement> map = new EnumMap<>(EntitlementApp.class);

        map.put(EntitlementApp.FINANCES, new AppEntitlement(
                AppEntitlement.PLAN_PAY,
                features(
                        "memberInvites", true,
                        "transfers", true,
                        "statementImport", true,
                        "unlimitedAccounts", true,
                        "unlimitedCards", true
                ),
                limits(
                        "accountsPf", null,
                        "accountsPj", null,
                        "cardsPerAccount", null
                )
        ));

        map.put(EntitlementApp.BUDGETS, new AppEntitlement(
                AppEntitlement.PLAN_PAY,
                features(
                        "financesIntegration", true,
                        "customPdf", true
                ),
                Collections.emptyMap()
        ));

        map.put(EntitlementApp.FITNESS, new AppEntitlement(
                AppEntitlement.PLAN_PAY,
                features(
                        "unlimitedStudents", true,
                        "unlimitedLibrary", true
                ),
                limits(
                        "activeStudents", null,
                        "workoutTemplates", null,
                        "mealTemplates", null
                )
        ));

        return Collections.unmodifiableMap(map);
    }

    private static Map<String, Boolean> features(Object... pairs) {
        Map<String, Boolean> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Boolean) pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, Integer> limits(Object... pairs) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Integer) pairs[i + 1]);
        }
        return Collections.unmodifiableMap(map);
    }
}
