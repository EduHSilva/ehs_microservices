package com.edu.silva.notifications.services.impl;

import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import com.edu.silva.notifications.repositories.EmailRepository;
import com.github.jknack.handlebars.Handlebars;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailServiceImplTest {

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
    void shouldPersistErrorStatusWhenSendingFails() {
        ReflectionTestUtils.setField(service, "emailFrom", "no-reply@example.com");
        Email email = new Email();
        email.setEmailTo("user@example.com");
        email.setSubject("Assunto");
        email.setContent("<html/>");
        when(mailSender.createMimeMessage()).thenThrow(new RuntimeException("smtp down"));

        service.sendEmail(email);

        assertThat(email.getStatus()).isEqualTo(StatusEmail.ERROR);
        verify(emailRepository).save(email);
    }
}
