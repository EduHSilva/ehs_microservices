package com.edu.silva.common;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AuditLoggerTest {

    private ch.qos.logback.classic.Logger auditLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        auditLogger = (ch.qos.logback.classic.Logger) LoggerFactory.getLogger("AUDIT");
        appender = new ListAppender<>();
        appender.start();
        auditLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        auditLogger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void shouldLogAuditInformationAtInfoLevel() {
        UUID entityId = UUID.fromString("11111111-2222-3333-4444-555555555555");

        AuditLogger.log("user-1", "UPDATE", "User", entityId, Map.of("field", "name"));

        assertThat(appender.list).hasSize(1);
        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.INFO);
        assertThat(event.getFormattedMessage())
                .contains("AUDIT actor=user-1")
                .contains("action=UPDATE")
                .contains("entity=User")
                .contains("entityId=" + entityId)
                .contains("details={field=name}");
    }

    @Test
    void shouldLogNullValuesGracefully() {
        AuditLogger.log(null, "DELETE", "User", null, null);

        assertThat(appender.list).hasSize(1);
        assertThat(appender.list.get(0).getFormattedMessage())
                .isEqualTo("AUDIT actor=null action=DELETE entity=User entityId=null details=null");
    }
}
