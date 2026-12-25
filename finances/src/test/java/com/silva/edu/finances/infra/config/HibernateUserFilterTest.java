package com.silva.edu.finances.infra.config;

import jakarta.persistence.EntityManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HibernateUserFilterTest {

    @Mock
    private EntityManager entityManager;

    @Mock
    private Session session;

    @Mock
    private Filter hibernateFilter;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private FilterChain chain;

    private HibernateUserFilter filter;

    @BeforeEach
    void setUp() {
        filter = new HibernateUserFilter();
        ReflectionTestUtils.setField(filter, "entityManager", entityManager);
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Test
    void skipsActuatorSwaggerDocsAndPingPaths() {
        assertThat(filter.shouldNotFilter(mockRequest("/actuator/health"))).isTrue();
        assertThat(filter.shouldNotFilter(mockRequest("/swagger-ui/index.html"))).isTrue();
        assertThat(filter.shouldNotFilter(mockRequest("/v3/api-docs"))).isTrue();
        assertThat(filter.shouldNotFilter(mockRequest("/ping"))).isTrue();
        assertThat(filter.shouldNotFilter(mockRequest("/accounts"))).isFalse();
        assertThat(filter.shouldNotFilter(mockRequest("/internal/assistant/snapshot"))).isFalse();
    }

    @Test
    void rejectsInvalidUserIdHeader() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn("not-a-uuid");

        filter.doFilter(request, response, chain);

        verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid X-User-ID");
        verifyNoInteractions(chain, entityManager);
    }

    @Test
    void rejectsMissingUserIdHeader() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn(null);

        filter.doFilter(request, response, chain);

        verify(response).sendError(HttpServletResponse.SC_UNAUTHORIZED, "X-User-ID is required");
        verifyNoInteractions(chain, entityManager);
    }

    @Test
    void enablesHibernateFilterAndClearsContextAfterChain() throws ServletException, IOException {
        UUID userId = UUID.randomUUID();
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn(userId.toString());
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("userFilter")).thenReturn(hibernateFilter);
        when(hibernateFilter.setParameter("userId", userId)).thenReturn(hibernateFilter);
        doAnswer(invocation -> {
            assertThat(UserContext.getUser()).isEqualTo(userId);
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        verify(session).enableFilter("userFilter");
        verify(hibernateFilter).setParameter("userId", userId);
        verify(chain).doFilter(request, response);
        assertThatThrownBy(UserContext::getUser).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void clearsContextWhenChainThrows() throws ServletException, IOException {
        UUID userId = UUID.randomUUID();
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn(userId.toString());
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("userFilter")).thenReturn(hibernateFilter);
        when(hibernateFilter.setParameter("userId", userId)).thenReturn(hibernateFilter);
        doThrow(new ServletException("failure")).when(chain).doFilter(request, response);

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(ServletException.class)
                .hasMessage("failure");

        assertThatThrownBy(UserContext::getUser).isInstanceOf(IllegalStateException.class);
        verify(response, never()).sendError(anyInt(), anyString());
    }

    @Test
    void doesNotTouchEntityManagerForSkippedPath() throws ServletException, IOException {
        when(request.getRequestURI()).thenReturn("/ping");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(entityManager, never()).unwrap(any());
    }

    @Test
    void parsesRolesHeaderAndMakesAdminAvailableDuringRequest() throws ServletException, IOException {
        UUID userId = UUID.randomUUID();
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn(userId.toString());
        when(request.getHeader("X-User-Roles")).thenReturn("FINANCES, admin");
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("userFilter")).thenReturn(hibernateFilter);
        when(hibernateFilter.setParameter("userId", userId)).thenReturn(hibernateFilter);
        doAnswer(invocation -> {
            assertThat(UserContext.getUser()).isEqualTo(userId);
            assertThat(UserContext.isAdmin()).isTrue();
            assertThat(UserContext.getRoles()).containsExactlyInAnyOrder("FINANCES", "ADMIN");
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        assertThat(UserContext.getRoles()).isEmpty();
        assertThat(UserContext.isAdmin()).isFalse();
    }

    @Test
    void leavesRolesEmptyWhenHeaderIsMissing() throws ServletException, IOException {
        UUID userId = UUID.randomUUID();
        when(request.getRequestURI()).thenReturn("/accounts");
        when(request.getHeader("X-User-ID")).thenReturn(userId.toString());
        when(request.getHeader("X-User-Roles")).thenReturn(null);
        when(entityManager.unwrap(Session.class)).thenReturn(session);
        when(session.enableFilter("userFilter")).thenReturn(hibernateFilter);
        when(hibernateFilter.setParameter("userId", userId)).thenReturn(hibernateFilter);
        doAnswer(invocation -> {
            assertThat(UserContext.isAdmin()).isFalse();
            assertThat(UserContext.getRoles()).isEmpty();
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    private HttpServletRequest mockRequest(String uri) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRequestURI()).thenReturn(uri);
        return req;
    }
}
