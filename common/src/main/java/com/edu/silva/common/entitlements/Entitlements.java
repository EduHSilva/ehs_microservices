package com.edu.silva.common.entitlements;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Entitlements de um usuário por app, no formato do contrato interno do
 * {@code payments} ({@code GET /internal/entitlements?userId=}).
 *
 * <p>Apps conhecidos ausentes na resposta (ou um fallback sem resposta) caem nos
 * valores FREE documentados do contrato, então nunca viram "ilimitado" por engano.</p>
 */
public final class Entitlements {

    public static final String APP_FINANCES = "FINANCES";
    public static final String APP_BUDGETS = "BUDGETS";
    public static final String APP_FITNESS = "FITNESS";

    private static final Map<String, AppEntitlement> FREE_APPS = buildFreeApps();

    private final UUID userId;
    private final Map<String, AppEntitlement> apps;

    public Entitlements(UUID userId, Map<String, AppEntitlement> apps) {
        this.userId = userId;
        Map<String, AppEntitlement> merged = new LinkedHashMap<>(FREE_APPS);
        if (apps != null) {
            apps.forEach((name, entitlement) -> {
                if (name == null || name.isBlank() || entitlement == null) {
                    return;
                }
                merged.put(normalize(name), entitlement);
            });
        }
        this.apps = Collections.unmodifiableMap(merged);
    }

    public UUID userId() {
        return userId;
    }

    /** Mapa imutável por nome de app (chaves em maiúsculas). */
    public Map<String, AppEntitlement> apps() {
        return apps;
    }

    public AppEntitlement app(String appName) {
        return appName == null ? null : apps.get(normalize(appName));
    }

    public boolean hasFeature(String appName, String feature) {
        AppEntitlement entitlement = app(appName);
        return entitlement != null && entitlement.hasFeature(feature);
    }

    public Integer limit(String appName, String limitName) {
        AppEntitlement entitlement = app(appName);
        return entitlement == null ? null : entitlement.limit(limitName);
    }

    /** Entitlements com todos os apps conhecidos no plano FREE (fallback seguro). */
    public static Entitlements free(UUID userId) {
        return new Entitlements(userId, Collections.emptyMap());
    }

    /** Valores FREE do app informado, conforme o contrato do {@code payments}. */
    public static AppEntitlement freeApp(String appName) {
        if (appName == null) {
            return new AppEntitlement(AppEntitlement.PLAN_FREE, Collections.emptyMap(), Collections.emptyMap());
        }
        return FREE_APPS.getOrDefault(normalize(appName),
                new AppEntitlement(AppEntitlement.PLAN_FREE, Collections.emptyMap(), Collections.emptyMap()));
    }

    private static Map<String, AppEntitlement> buildFreeApps() {
        Map<String, AppEntitlement> free = new LinkedHashMap<>();

        free.put(APP_FINANCES, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                Map.of(
                        "memberInvites", false,
                        "transfers", false,
                        "statementImport", false,
                        "unlimitedAccounts", false,
                        "unlimitedCards", false
                ),
                Map.of(
                        "accountsPf", 1,
                        "accountsPj", 1,
                        "cardsPerAccount", 1
                )
        ));

        free.put(APP_BUDGETS, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                Map.of(
                        "financesIntegration", false,
                        "customPdf", false
                ),
                Collections.emptyMap()
        ));

        free.put(APP_FITNESS, new AppEntitlement(
                AppEntitlement.PLAN_FREE,
                Map.of(
                        "unlimitedStudents", false,
                        "unlimitedLibrary", false
                ),
                Map.of(
                        "activeStudents", 10,
                        "workoutTemplates", 5,
                        "mealTemplates", 5
                )
        ));

        return Collections.unmodifiableMap(free);
    }

    private static String normalize(String name) {
        return name.trim().toUpperCase(Locale.ROOT);
    }
}
