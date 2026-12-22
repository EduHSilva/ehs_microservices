package com.edu.silva.common.dtos;

import com.edu.silva.common.enums.EmailType;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EmailDTOTest {

    @Test
    void shouldSupportAllArgsConstructorAndGetters() {
        UUID userId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        Map<String, Object> variables = Map.of("name", "Eduardo");

        EmailDTO dto = new EmailDTO(
                userId,
                "eduardo",
                "eduardo@example.com",
                "pt-BR",
                EmailType.NEW_USER,
                "https://app.example/confirm",
                variables);

        assertThat(dto.getUserID()).isEqualTo(userId);
        assertThat(dto.getUsername()).isEqualTo("eduardo");
        assertThat(dto.getEmailTo()).isEqualTo("eduardo@example.com");
        assertThat(dto.getLocaleTag()).isEqualTo("pt-BR");
        assertThat(dto.getEmailType()).isEqualTo(EmailType.NEW_USER);
        assertThat(dto.getBtnURL()).isEqualTo("https://app.example/confirm");
        assertThat(dto.getVariables()).isEqualTo(variables);
    }

    @Test
    void shouldSupportNoArgsConstructorAndSetters() {
        EmailDTO dto = new EmailDTO();
        UUID userId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        Map<String, Object> variables = Map.of("code", "123");

        dto.setUserID(userId);
        dto.setUsername("user");
        dto.setEmailTo("user@example.com");
        dto.setLocaleTag("en-US");
        dto.setEmailType(EmailType.PASSWORD_RESET);
        dto.setBtnURL("https://app.example/reset");
        dto.setVariables(variables);

        assertThat(dto.getUserID()).isEqualTo(userId);
        assertThat(dto.getUsername()).isEqualTo("user");
        assertThat(dto.getEmailTo()).isEqualTo("user@example.com");
        assertThat(dto.getLocaleTag()).isEqualTo("en-US");
        assertThat(dto.getEmailType()).isEqualTo(EmailType.PASSWORD_RESET);
        assertThat(dto.getBtnURL()).isEqualTo("https://app.example/reset");
        assertThat(dto.getVariables()).isEqualTo(variables);
    }

    @Test
    void shouldStartEmptyWithNoArgsConstructor() {
        EmailDTO dto = new EmailDTO();

        assertThat(dto.getUserID()).isNull();
        assertThat(dto.getUsername()).isNull();
        assertThat(dto.getEmailTo()).isNull();
        assertThat(dto.getLocaleTag()).isNull();
        assertThat(dto.getEmailType()).isNull();
        assertThat(dto.getBtnURL()).isNull();
        assertThat(dto.getVariables()).isNull();
    }
}
