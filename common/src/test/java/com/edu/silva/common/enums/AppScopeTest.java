package com.edu.silva.common.enums;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AppScopeTest {

    @Test
    void shouldExposeRequiredRolesPerScope() {
        assertThat(AppScope.ADMIN.requiredRoles()).containsExactly("ADMIN");
        assertThat(AppScope.FINANCES.requiredRoles()).containsExactly("FINANCES");
        assertThat(AppScope.BUDGETS.requiredRoles()).containsExactly("BUDGETS");
        assertThat(AppScope.SHOPS.requiredRoles()).containsExactly("SHOPS");
        assertThat(AppScope.STUDY.requiredRoles()).containsExactly("STUDY");
        assertThat(AppScope.FITNESS.requiredRoles())
                .containsExactlyInAnyOrder("HEALTH_USER", "HEALTH_PERSONAL", "HEALTH_NUTRITIONIST");
    }

    @Test
    void shouldExposeSignupRoles() {
        assertThat(AppScope.ADMIN.signupRoles()).isEmpty();
        assertThat(AppScope.FINANCES.signupRoles()).containsExactly("FINANCES");
        assertThat(AppScope.BUDGETS.signupRoles()).containsExactly("BUDGETS");
        assertThat(AppScope.SHOPS.signupRoles()).containsExactly("SHOPS");
        assertThat(AppScope.STUDY.signupRoles()).containsExactly("STUDY");
        assertThat(AppScope.FITNESS.signupRoles()).containsExactly("HEALTH_USER");
    }

    @Test
    void shouldDenyWhenRolesAreNullOrEmpty() {
        assertThat(AppScope.FINANCES.allows(null)).isFalse();
        assertThat(AppScope.FINANCES.allows(Set.of())).isFalse();
    }

    @Test
    void shouldAllowWhenRoleMatchesScope() {
        assertThat(AppScope.FINANCES.allows(List.of("FINANCES"))).isTrue();
        assertThat(AppScope.SHOPS.allows(List.of("SHOPS"))).isTrue();
        assertThat(AppScope.STUDY.allows(List.of("STUDY"))).isTrue();
        assertThat(AppScope.FITNESS.allows(List.of("HEALTH_USER"))).isTrue();
        assertThat(AppScope.FITNESS.allows(List.of("HEALTH_PERSONAL"))).isTrue();
        assertThat(AppScope.FITNESS.allows(List.of("HEALTH_NUTRITIONIST"))).isTrue();
    }

    @Test
    void shouldDenyWhenNoRoleMatches() {
        assertThat(AppScope.FINANCES.allows(List.of("STUDY"))).isFalse();
        assertThat(AppScope.FITNESS.allows(List.of("FINANCES"))).isFalse();
    }

    @Test
    void shouldAllowAnyScopeForAdminRole() {
        for (AppScope scope : AppScope.values()) {
            assertThat(scope.allows(List.of("ADMIN")))
                    .as("scope %s", scope)
                    .isTrue();
            assertThat(scope.allows(List.of("FINANCES", AppScope.ADMIN_ROLE)))
                    .as("scope %s with admin role", scope)
                    .isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"finances", "FINANCES", "Finances"})
    void shouldResolveScopeFromServiceIgnoringCase(String service) {
        assertThat(AppScope.fromService(service)).contains(AppScope.FINANCES);
        assertThat(AppScope.fromName(service)).contains(AppScope.FINANCES);
    }

    @Test
    void shouldResolveAllKnownServices() {
        assertThat(AppScope.fromService("admin")).contains(AppScope.ADMIN);
        assertThat(AppScope.fromService("budgets")).contains(AppScope.BUDGETS);
        assertThat(AppScope.fromService("shops")).contains(AppScope.SHOPS);
        assertThat(AppScope.fromService("study")).contains(AppScope.STUDY);
        assertThat(AppScope.fromService("fitness")).contains(AppScope.FITNESS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldReturnEmptyForBlankService(String service) {
        assertThat(AppScope.fromService(service)).isEmpty();
        assertThat(AppScope.fromName(service)).isEmpty();
    }

    @Test
    void shouldReturnEmptyForNullOrUnknownService() {
        assertThat(AppScope.fromService(null)).isEmpty();
        assertThat(AppScope.fromService("payments")).isEmpty();
        assertThat(AppScope.fromName("notifications")).isEmpty();
    }

    @Test
    void shouldListAppsAccessibleForRoles() {
        assertThat(AppScope.appsFor(List.of("FINANCES"))).containsExactly(AppScope.FINANCES);
        assertThat(AppScope.appsFor(List.of("BUDGETS", "STUDY")))
                .containsExactlyInAnyOrder(AppScope.BUDGETS, AppScope.STUDY);
        assertThat(AppScope.appsFor(List.of("HEALTH_NUTRITIONIST"))).containsExactly(AppScope.FITNESS);
    }

    @Test
    void shouldListAllAppsForAdminRole() {
        assertThat(AppScope.appsFor(List.of("ADMIN")))
                .containsExactlyInAnyOrder(AppScope.values());
    }

    @Test
    void shouldListNoAppsForNullOrEmptyRoles() {
        assertThat(AppScope.appsFor(null)).isEmpty();
        assertThat(AppScope.appsFor(List.of())).isEmpty();
    }
}
