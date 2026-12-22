package com.edu.silva.notifications.services.impl;

import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import com.edu.silva.notifications.repositories.EmailRepository;
import com.github.jknack.handlebars.Handlebars;
import com.github.jknack.handlebars.Template;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailServiceImplCoverageTest {

    @Mock
    private EmailRepository emailRepository;
    @Mock
    private JavaMailSender mailSender;
    @Mock
    private Handlebars handlebars;
    @Mock
    private I18nServiceImpl i18n;

    @InjectMocks
    private EmailServiceImpl service;

    @Test
    void shouldSendEmailAndPersistSentStatus() {
        ReflectionTestUtils.setField(service, "emailFrom", "no-reply@example.com");
        Email email = new Email();
        email.setEmailTo("user@example.com");
        email.setSubject("Assunto");
        email.setContent("<html/>");
        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        service.sendEmail(email);

        assertThat(email.getStatus()).isEqualTo(StatusEmail.SENT);
        assertThat(email.getEmailFrom()).isEqualTo("no-reply@example.com");
        assertThat(email.getSentDate()).isNotNull();
        verify(mailSender).send(mimeMessage);
        verify(emailRepository).save(email);
    }

    @Test
    void shouldRenderTemplateWithLocaleFooterAndDefaults() throws IOException {
        Locale locale = Locale.forLanguageTag("pt-BR");
        Template template = mock(Template.class);
        when(handlebars.compile("email")).thenReturn(template);
        when(i18n.getMessage("footer", locale)).thenReturn("rodapé");
        when(template.apply(anyMap())).thenReturn("<html>ok</html>");
        Map<String, Object> vars = new HashMap<>();
        vars.put("body", "Corpo");

        String result = service.render("email", locale, vars);

        assertThat(result).isEqualTo("<html>ok</html>");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(template).apply(captor.capture());
        assertThat(captor.getValue())
                .containsEntry("locale", "pt-BR")
                .containsEntry("footer", "rodapé")
                .containsEntry("title", "")
                .containsEntry("body", "Corpo");
        assertThat(vars).doesNotContainKey("locale");
    }

    @Test
    void shouldWrapTemplateCompilationErrors() throws IOException {
        when(handlebars.compile("missing")).thenThrow(new IOException("template não encontrado"));

        assertThatThrownBy(() -> service.render("missing", Locale.ENGLISH, Map.of()))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Erro ao renderizar template: missing")
                .hasCauseInstanceOf(IOException.class);
    }
}
