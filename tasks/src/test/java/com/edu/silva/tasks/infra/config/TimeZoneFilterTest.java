package com.edu.silva.tasks.infra.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TimeZoneFilterTest {

    private static final ZoneId NON_DEFAULT_ZONE = ZoneId.systemDefault().equals(ZoneId.of("Asia/Tokyo"))
            ? ZoneId.of("Europe/Berlin")
            : ZoneId.of("Asia/Tokyo");

    private final TimeZoneFilter filter = new TimeZoneFilter();

    @AfterEach
    void tearDown() {
        RequestTimeZone.clear();
    }

    @Test
    void shouldSetValidHeaderZoneDuringRequestAndClearAfterwards() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);
        when(request.getHeader("X-Time-Zone")).thenReturn(NON_DEFAULT_ZONE.getId());

        AtomicReference<ZoneId> zoneInsideChain = new AtomicReference<>();
        doAnswer(invocation -> {
            zoneInsideChain.set(RequestTimeZone.get());
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilterInternal(request, response, chain);

        assertThat(zoneInsideChain.get()).isEqualTo(NON_DEFAULT_ZONE);
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
        assertThat(RequestTimeZone.get()).isNotEqualTo(NON_DEFAULT_ZONE);
    }

    @Test
    void shouldFallbackToSystemDefaultForInvalidHeader() throws Exception {
        RequestTimeZone.set(NON_DEFAULT_ZONE.getId());
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);
        when(request.getHeader("X-Time-Zone")).thenReturn("Invalid/Zone");

        AtomicReference<ZoneId> zoneInsideChain = new AtomicReference<>();
        doAnswer(invocation -> {
            zoneInsideChain.set(RequestTimeZone.get());
            return null;
        }).when(chain).doFilter(request, response);

        filter.doFilterInternal(request, response, chain);

        assertThat(zoneInsideChain.get()).isEqualTo(ZoneId.systemDefault());
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
    }

    @Test
    void shouldFallbackToSystemDefaultWhenHeaderIsMissingOrBlank() throws Exception {
        for (String header : new String[]{null, "", "   "}) {
            HttpServletRequest request = mock(HttpServletRequest.class);
            HttpServletResponse response = mock(HttpServletResponse.class);
            FilterChain chain = mock(FilterChain.class);
            when(request.getHeader("X-Time-Zone")).thenReturn(header);

            AtomicReference<ZoneId> zoneInsideChain = new AtomicReference<>();
            doAnswer(invocation -> {
                zoneInsideChain.set(RequestTimeZone.get());
                return null;
            }).when(chain).doFilter(request, response);

            filter.doFilterInternal(request, response, chain);

            assertThat(zoneInsideChain.get()).isEqualTo(ZoneId.systemDefault());
            assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
        }
    }

    @Test
    void shouldClearZoneEvenWhenChainThrows() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);
        when(request.getHeader("X-Time-Zone")).thenReturn(NON_DEFAULT_ZONE.getId());
        try {
            doThrow(new ServletException("boom")).when(chain).doFilter(request, response);
        } catch (Exception ignored) {
        }

        assertThatThrownBy(() -> filter.doFilterInternal(request, response, chain))
                .isInstanceOf(ServletException.class);

        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
        assertThat(RequestTimeZone.get()).isNotEqualTo(NON_DEFAULT_ZONE);
    }
}
