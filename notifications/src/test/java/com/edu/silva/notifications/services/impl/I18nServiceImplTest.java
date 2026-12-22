package com.edu.silva.notifications.services.impl;

import com.edu.silva.notifications.configs.I18nConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.MessageSource;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class I18nServiceImplTest {

    @Mock
    private MessageSource messageSource;

    @InjectMocks
    private I18nServiceImpl service;

    @Test
    void shouldDelegateToMessageSourceWithArgs() {
        Locale locale = Locale.forLanguageTag("pt-BR");
        when(messageSource.getMessage(eq("welcome.body"), any(), eq(locale))).thenReturn("Olá Ana");

        String result = service.getMessage("welcome.body", locale, "Ana", 1);

        assertThat(result).isEqualTo("Olá Ana");
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(messageSource).getMessage(eq("welcome.body"), argsCaptor.capture(), eq(locale));
        assertThat(argsCaptor.getValue()).containsExactly("Ana", 1);
    }

    @Test
    void shouldResolveMessagesFromConfiguredBundles() {
        I18nServiceImpl i18n = new I18nServiceImpl(new I18nConfig().messageSource());
        Locale ptBr = Locale.forLanguageTag("pt-BR");

        assertThat(i18n.getMessage("welcome.subject", ptBr)).isEqualTo("Bem-vindo!");
        assertThat(i18n.getMessage("welcome.body", ptBr, "Ana"))
                .isEqualTo("Olá Ana, bem-vindo a nossa plataforma.");
        assertThat(i18n.getMessage("welcome.subject", Locale.ENGLISH)).isEqualTo("Welcome!");
    }
}
