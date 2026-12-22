package com.edu.silva.tasks.infra.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

class RequestTimeZoneTest {

    private static final ZoneId NON_DEFAULT_ZONE = ZoneId.systemDefault().equals(ZoneId.of("Asia/Tokyo"))
            ? ZoneId.of("Europe/Berlin")
            : ZoneId.of("Asia/Tokyo");

    @AfterEach
    void tearDown() {
        RequestTimeZone.clear();
    }

    @Test
    void shouldUseConfiguredZoneForGetAndToday() {
        ZoneId zone = ZoneId.of("America/Sao_Paulo");
        RequestTimeZone.set(zone.getId());

        assertThat(RequestTimeZone.get()).isEqualTo(zone);
        assertThat(RequestTimeZone.today()).isEqualTo(LocalDate.now(zone));
    }

    @Test
    void shouldReturnSystemDefaultWhenNotConfigured() {
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
    }

    @Test
    void shouldIgnoreNullBlankAndInvalidZones() {
        RequestTimeZone.set(NON_DEFAULT_ZONE.getId());
        RequestTimeZone.set(null);
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());

        RequestTimeZone.set(NON_DEFAULT_ZONE.getId());
        RequestTimeZone.set("   ");
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());

        RequestTimeZone.set(NON_DEFAULT_ZONE.getId());
        RequestTimeZone.set("Not/AZone");
        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
    }

    @Test
    void shouldClearConfiguredZone() {
        RequestTimeZone.set(NON_DEFAULT_ZONE.getId());
        RequestTimeZone.clear();

        assertThat(RequestTimeZone.get()).isEqualTo(ZoneId.systemDefault());
        assertThat(RequestTimeZone.get()).isNotEqualTo(NON_DEFAULT_ZONE);
    }
}
