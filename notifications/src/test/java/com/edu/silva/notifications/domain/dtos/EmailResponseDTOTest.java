package com.edu.silva.notifications.domain.dtos;

import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmailResponseDTOTest {

    @Test
    void shouldMapEmailToResponseDto() {
        UUID id = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        LocalDateTime sentDate = LocalDateTime.of(2025, 1, 2, 3, 4, 5);
        Email email = new Email();
        email.setId(id);
        email.setUserID(userId);
        email.setEmailFrom("no-reply@example.com");
        email.setEmailTo("user@example.com");
        email.setSubject("Assunto");
        email.setContent("<html/>");
        email.setSentDate(sentDate);
        email.setStatus(StatusEmail.ERROR);

        EmailResponseDTO dto = EmailResponseDTO.from(email);

        assertThat(dto.id()).isEqualTo(id);
        assertThat(dto.userID()).isEqualTo(userId);
        assertThat(dto.emailFrom()).isEqualTo("no-reply@example.com");
        assertThat(dto.emailTo()).isEqualTo("user@example.com");
        assertThat(dto.subject()).isEqualTo("Assunto");
        assertThat(dto.sentDate()).isEqualTo(sentDate);
        assertThat(dto.status()).isEqualTo(StatusEmail.ERROR);
    }
}
