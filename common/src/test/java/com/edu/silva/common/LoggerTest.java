package com.edu.silva.common;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LoggerTest {

    private ch.qos.logback.classic.Logger targetLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        targetLogger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.class);
        appender = new ListAppender<>();
        appender.start();
        targetLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        targetLogger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void shouldLogRequestInformation() {
        Logger.log("user-1", "GET", "/budgets", "budgets",
                Map.of("status", 200), "10.0.0.1");

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage())
                .contains("AUDIT")
                .contains("User    : user-1")
                .contains("Service : budgets")
                .contains("Method  : GET")
                .contains("Path    : /budgets")
                .contains("IP      : 10.0.0.1")
                .contains("Meta    : {status=200}");
    }

    @Test
    void shouldLogAnonymousUserAndNullMetadata() {
        Logger.log(null, "POST", "/payments", "payments", null, null);

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getFormattedMessage())
                .contains("User    : anonymous")
                .contains("Method  : POST")
                .contains("Path    : /payments")
                .contains("Service : payments")
                .contains("Meta    : null");
    }
}
