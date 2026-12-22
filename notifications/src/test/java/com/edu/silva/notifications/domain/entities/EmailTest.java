package com.edu.silva.notifications.domain.entities;

import com.edu.silva.notifications.domain.enums.StatusEmail;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmailTest {

    @Test
    void shouldCreateWithAllArgsConstructor() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        LocalDateTime sentDate = LocalDateTime.of(2025, 1, 2, 3, 4, 5);

        Email email = new Email(
                id,
                userId,
                "no-reply@example.com",
                "user@example.com",
                "Assunto",
                "<html/>",
                sentDate,
                StatusEmail.SENT
        );

        assertThat(email.getId()).isEqualTo(id);
        assertThat(email.getUserID()).isEqualTo(userId);
        assertThat(email.getEmailFrom()).isEqualTo("no-reply@example.com");
        assertThat(email.getEmailTo()).isEqualTo("user@example.com");
        assertThat(email.getSubject()).isEqualTo("Assunto");
        assertThat(email.getContent()).isEqualTo("<html/>");
        assertThat(email.getSentDate()).isEqualTo(sentDate);
        assertThat(email.getStatus()).isEqualTo(StatusEmail.SENT);
    }

    @Test
    void shouldUseNoArgsConstructorAndSetters() {
        UUID id = UUID.randomUUID();
        Email email = new Email();
        email.setId(id);
        email.setEmailTo("user@example.com");
        email.setSubject("Assunto");
        email.setStatus(StatusEmail.ERROR);

        assertThat(email.getId()).isEqualTo(id);
        assertThat(email.getEmailTo()).isEqualTo("user@example.com");
        assertThat(email.getSubject()).isEqualTo("Assunto");
        assertThat(email.getStatus()).isEqualTo(StatusEmail.ERROR);
    }

    @Test
    void shouldCompareByValue() {
        UUID id = UUID.randomUUID();
        Email first = new Email();
        first.setId(id);
        first.setEmailTo("user@example.com");
        Email second = new Email();
        second.setId(id);
        second.setEmailTo("user@example.com");
        Email different = new Email();
        different.setId(id);
        different.setEmailTo("other@example.com");

        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        assertThat(first).isNotEqualTo(different);
    }
}
