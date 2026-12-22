package com.edu.silva.budgets.infra.config;

import jakarta.persistence.EntityManager;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenantFilterTest {

    @Mock
    private EntityManager entityManager;
    @Mock
    private Session session;
    @Mock
    private Filter filter;

    private TenantFilter tenantFilter;

    @BeforeEach
    void setUp() {
        tenantFilter = new TenantFilter();
        ReflectionTestUtils.setField(tenantFilter, "entityManager", entityManager);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void shouldReturnCurrentUserFromContext() {
        UUID userId = UUID.randomUUID();
        UserContext.setUser(userId);

        assertThat(tenantFilter.currentUserId()).isEqualTo(userId);
    }

    @Test
    void shouldFailWhenUserContextIsMissing() {
        assertThatThrownBy(() -> tenantFilter.currentUserId())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("User context is missing");
    }

    @Test
    void shouldEnableUserFilterWithCurrentUser() {
        UUID userId = UUID.randomUUID();
        UserContext.setUser(userId);
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("userFilter")).thenReturn(filter);

        tenantFilter.apply();

        verify(entityManager).unwrap(Session.class);
        verify(session).enableFilter("userFilter");
        verify(filter).setParameter("userId", userId);
    }

    @Test
    void shouldNotTouchEntityManagerWhenApplyingWithoutUserContext() {
        assertThatThrownBy(() -> tenantFilter.apply())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("User context is missing");

        verifyNoInteractions(entityManager);
    }
}
