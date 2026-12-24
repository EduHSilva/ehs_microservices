package com.edu.silva.common.entitlements;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EntitlementsTest {

    @Test
    void shouldExposeFinancesFreeDefaults() {
        Entitlements entitlements = Entitlements.free(UUID.randomUUID());

        assertThat(entitlements.hasFeature(Entitlements.APP_FINANCES, "memberInvites")).isFalse();
        assertThat(entitlements.hasFeature(Entitlements.APP_FINANCES, "transfers")).isFalse();
        assertThat(entitlements.hasFeature(Entitlements.APP_FINANCES, "statementImport")).isFalse();
        assertThat(entitlements.hasFeature(Entitlements.APP_FINANCES, "unlimitedAccounts")).isFalse();
        assertThat(entitlements.hasFeature(Entitlements.APP_FINANCES, "unlimitedCards")).isFalse();
        assertThat(entitlements.limit(Entitlements.APP_FINANCES, "accountsPf")).isEqualTo(1);
        assertThat(entitlements.limit(Entitlements.APP_FINANCES, "accountsPj")).isEqualTo(1);
        assertThat(entitlements.limit(Entitlements.APP_FINANCES, "cardsPerAccount")).isEqualTo(1);
        AppEntitlement finances = entitlements.app("finances");
        assertThat(finances.isFree()).isTrue();
        assertThat(finances.isPaid()).isFalse();
    }

    @Test
    void shouldAllowNullLimitMeaningUnlimited() {
        Map<String, Integer> limits = new HashMap<>();
        limits.put("accountsPf", null);
        limits.put("cardsPerAccount", null);
        AppEntitlement paid = new AppEntitlement("pay", Map.of("transfers", true), limits);

        assertThat(paid.plan()).isEqualTo(AppEntitlement.PLAN_PAY);
        assertThat(paid.isPaid()).isTrue();
        assertThat(paid.hasFeature("transfers")).isTrue();
        assertThat(paid.limit("accountsPf")).isNull();
        assertThat(paid.limit("cardsPerAccount")).isNull();
        assertThat(paid.limit("missing")).isNull();
    }

    @Test
    void shouldMergeProvidedAppsOverKnownFreeDefaults() {
        UUID userId = UUID.randomUUID();
        Map<String, Integer> paidLimits = new HashMap<>();
        paidLimits.put("accountsPf", null);
        paidLimits.put("accountsPj", null);
        paidLimits.put("cardsPerAccount", null);
        AppEntitlement paidFinances = new AppEntitlement(
                "PAY",
                Map.of("memberInvites", true, "transfers", true, "statementImport", true,
                        "unlimitedAccounts", true, "unlimitedCards", true),
                paidLimits);

        Entitlements entitlements = new Entitlements(userId, Map.of("financeS", paidFinances));

        assertThat(entitlements.userId()).isEqualTo(userId);
        assertThat(entitlements.app(Entitlements.APP_FINANCES)).isSameAs(paidFinances);
        assertThat(entitlements.hasFeature("FINANCES", "transfers")).isTrue();
        assertThat(entitlements.limit("FINANCES", "accountsPf")).isNull();
        // Apps não informados permanecem nos padrões FREE.
        assertThat(entitlements.limit(Entitlements.APP_FITNESS, "activeStudents")).isEqualTo(10);
    }

    @Test
    void shouldIgnoreInvalidEntriesAndTreatUnknownAsFree() {
        Map<String, AppEntitlement> apps = new HashMap<>();
        apps.put(null, Entitlements.freeApp("FINANCES"));
        apps.put(" ", Entitlements.freeApp("FINANCES"));
        apps.put("UNKNOWN", null);
        Entitlements entitlements = new Entitlements(UUID.randomUUID(), apps);

        assertThat(entitlements.app("unknown")).isNull();
        assertThat(entitlements.hasFeature("unknown", "anything")).isFalse();
        assertThat(entitlements.limit("unknown", "anything")).isNull();
        assertThat(entitlements.app(null)).isNull();
        assertThat(Entitlements.freeApp(null).isFree()).isTrue();
        assertThat(Entitlements.free(null).userId()).isNull();
    }

    @Test
    void shouldNormalizePlanAndMissingFeatureValues() {
        Map<String, Boolean> features = new HashMap<>();
        features.put("transfers", null);
        features.put("memberInvites", Boolean.FALSE);
        features.put("statementImport", Boolean.TRUE);
        AppEntitlement entitlement = new AppEntitlement("  ", features,
                Collections.singletonMap("accountsPf", 2));

        assertThat(entitlement.plan()).isEqualTo(AppEntitlement.PLAN_FREE);
        assertThat(entitlement.hasFeature("transfers")).isFalse();
        assertThat(entitlement.hasFeature("memberInvites")).isFalse();
        assertThat(entitlement.hasFeature("statementImport")).isTrue();
        assertThat(entitlement.hasFeature(null)).isFalse();
        assertThat(entitlement.limit(null)).isNull();
        assertThat(entitlement.limit("accountsPf")).isEqualTo(2);
    }

    @Test
    void shouldNormalizeConfigDefaultsAndDisableCallingWhenBlank() {
        EntitlementsClientConfig disabled = new EntitlementsClientConfig("  ", " ", null, null, null, 0);

        assertThat(disabled.hasEndpoint()).isFalse();
        assertThat(disabled.baseUrl()).isNull();
        assertThat(disabled.internalToken()).isNull();
        assertThat(disabled.requestTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(disabled.cacheTtl()).isEqualTo(Duration.ofSeconds(60));
        assertThat(disabled.staleTtl()).isEqualTo(Duration.ofHours(24));
        assertThat(disabled.maxEntries()).isEqualTo(10_000);

        EntitlementsClientConfig configured = new EntitlementsClientConfig(
                "http://payments:8282///", " secret ", Duration.ofSeconds(2),
                Duration.ofSeconds(5), Duration.ofHours(1), 50);
        assertThat(configured.hasEndpoint()).isTrue();
        assertThat(configured.baseUrl()).isEqualTo("http://payments:8282");
        assertThat(configured.internalToken()).isEqualTo("secret");
        assertThat(configured.requestTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(configured.cacheTtl()).isEqualTo(Duration.ofSeconds(5));
        assertThat(configured.staleTtl()).isEqualTo(Duration.ofHours(1));
        assertThat(configured.maxEntries()).isEqualTo(50);
    }
}
