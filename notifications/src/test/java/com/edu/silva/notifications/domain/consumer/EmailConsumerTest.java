package com.edu.silva.notifications.domain.consumer;

import com.edu.silva.common.dtos.EmailDTO;
import com.edu.silva.common.enums.EmailType;
import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.services.impl.EmailServiceImpl;
import com.edu.silva.notifications.services.impl.I18nServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailConsumerTest {

    @Mock
    private EmailServiceImpl emailService;
    @Mock
    private I18nServiceImpl i18n;

    @InjectMocks
    private EmailConsumer consumer;

    @Test
    void shouldIgnoreEmailWithoutType() {
        EmailDTO dto = new EmailDTO();
        dto.setEmailType(null);

        consumer.listenEmailQueue(dto);

        verify(emailService, never()).sendEmail(any());
    }

    @Test
    void shouldHandleNullLocaleAndMissingVariables() {
        EmailDTO dto = new EmailDTO();
        dto.setUserID(java.util.UUID.randomUUID());
        dto.setEmailTo("user@example.com");
        dto.setEmailType(EmailType.FINANCES_ACCOUNT_REMOVED);
        dto.setLocaleTag(null);
        dto.setUsername(null);
        dto.setBtnURL(null);
        dto.setVariables(null);

        when(i18n.getMessage(eq("financesRemoved.subject"), any())).thenReturn("Assunto");
        when(i18n.getMessage(eq("financesRemoved.body"), any(), any(), any(), any())).thenReturn("Corpo");
        when(emailService.render(eq("email"), any(), any())).thenReturn("<html/>");

        consumer.listenEmailQueue(dto);

        ArgumentCaptor<Map<String, Object>> vars = ArgumentCaptor.forClass(Map.class);
        verify(emailService).render(eq("email"), any(), vars.capture());
        assertThat(vars.getValue()).containsKeys("body", "title", "username", "buttonUrl", "buttonLabel");
        ArgumentCaptor<Email> sent = ArgumentCaptor.forClass(Email.class);
        verify(emailService).sendEmail(sent.capture());
        assertThat(sent.getValue().getSubject()).isEqualTo("Assunto");
        assertThat(sent.getValue().getContent()).isEqualTo("<html/>");
    }
}
