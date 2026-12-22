package com.edu.silva.common;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LogEventTest {

    @Test
    void shouldExposeAllFields() {
        Instant now = Instant.parse("2026-12-01T10:15:30Z");
        Map<String, Object> metadata = Map.of("status", 200);

        LogEvent event = new LogEvent(
                now, "user-1", "GET", "/budgets", "budgets", "127.0.0.1", metadata);

        assertThat(event.getTimestamp()).isEqualTo(now);
        assertThat(event.getUserID()).isEqualTo("user-1");
        assertThat(event.getMethod()).isEqualTo("GET");
        assertThat(event.getPath()).isEqualTo("/budgets");
        assertThat(event.getService()).isEqualTo("budgets");
        assertThat(event.getIp()).isEqualTo("127.0.0.1");
        assertThat(event.getMetadata()).isEqualTo(metadata);
    }

    @Test
    void shouldFormatToStringWithUser() {
        Instant now = Instant.parse("2026-12-01T10:15:30Z");

        LogEvent event = new LogEvent(
                now, "user-1", "POST", "/payments", "payments", "10.0.0.1",
                Map.of("amount", 42));

        String text = event.toString();

        assertThat(text)
                .contains("===================== AUDIT =====================")
                .contains("Time    : " + now)
                .contains("User    : user-1")
                .contains("Service : payments")
                .contains("Method  : POST")
                .contains("Path    : /payments")
                .contains("IP      : 10.0.0.1")
                .contains("Meta    : {amount=42}")
                .contains("================================================");
    }

    @Test
    void shouldUseAnonymousWhenUserIsNull() {
        LogEvent event = new LogEvent(
                Instant.EPOCH, null, "GET", "/ping", "payments", null, null);

        String text = event.toString();

        assertThat(text).contains("User    : anonymous");
        assertThat(text).contains("Meta    : null");
    }

    @Test
    void shouldAllowMutatingNonFinalFields() {
        LogEvent event = new LogEvent(
                Instant.EPOCH, null, "GET", "/old", "old", "1.1.1.1", Map.of("a", "b"));
        Instant later = Instant.parse("2026-12-02T00:00:00Z");

        event.setTimestamp(later);
        event.setUserID("user-2");
        event.setMethod("PATCH");
        event.setPath("/new");
        event.setService("new-service");
        event.setIp("2.2.2.2");

        assertThat(event.getTimestamp()).isEqualTo(later);
        assertThat(event.getUserID()).isEqualTo("user-2");
        assertThat(event.getMethod()).isEqualTo("PATCH");
        assertThat(event.getPath()).isEqualTo("/new");
        assertThat(event.getService()).isEqualTo("new-service");
        assertThat(event.getIp()).isEqualTo("2.2.2.2");
    }
}
