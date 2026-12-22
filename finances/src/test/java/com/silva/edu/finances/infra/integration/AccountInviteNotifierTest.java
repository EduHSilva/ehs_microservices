package com.silva.edu.finances.infra.integration;

import com.edu.silva.common.dtos.EmailDTO;
import com.edu.silva.common.enums.EmailType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountInviteNotifierTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private AmqpAdmin amqpAdmin;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    private AccountInviteNotifier notifier(boolean enabled) {
        return new AccountInviteNotifier(rabbitTemplate, amqpAdmin, objectMapper, enabled,
                "default.notifications", "https://app.example.com///", "/app/finances/?invite=");
    }

    @Test
    void doesNothingWhenDisabled() {
        notifier(false).sendInvite("user@example.com", "Ana", UUID.randomUUID(), "Dono", "Conta", "token-1");

        verifyNoInteractions(rabbitTemplate, amqpAdmin);
    }

    @Test
    void sendsInviteMessage() throws Exception {
        UUID userId = UUID.randomUUID();
        notifier(true).sendInvite("user@example.com", "Ana", userId, "Dono", "Conta", "token-1");

        ArgumentCaptor<Queue> queueCaptor = ArgumentCaptor.forClass(Queue.class);
        verify(amqpAdmin).declareQueue(queueCaptor.capture());
        assertThat(queueCaptor.getValue().getName()).isEqualTo("default.notifications");
        assertThat(queueCaptor.getValue().isDurable()).isTrue();
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(eq(""), eq("default.notifications"), captor.capture());

        Message message = captor.getValue();
        MessageProperties props = message.getMessageProperties();
        assertThat(props.getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
        assertThat(props.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);

        EmailDTO payload = objectMapper.readValue(message.getBody(), EmailDTO.class);
        assertThat(payload.getUserID()).isEqualTo(userId);
        assertThat(payload.getUsername()).isEqualTo("Ana");
        assertThat(payload.getEmailTo()).isEqualTo("user@example.com");
        assertThat(payload.getLocaleTag()).isEqualTo("pt-BR");
        assertThat(payload.getEmailType()).isEqualTo(EmailType.FINANCES_ACCOUNT_INVITE);
        assertThat(payload.getBtnURL()).isEqualTo("https://app.example.com/app/finances/?invite=token-1");
        assertThat(payload.getVariables()).containsEntry("owner", "Dono").containsEntry("account", "Conta");
    }

    @Test
    void fallsBackToEmailWhenNameIsBlank() throws Exception {
        notifier(true).sendInvite("user@example.com", "  ", null, "Dono", "Conta", "token-2");

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(eq(""), eq("default.notifications"), captor.capture());

        EmailDTO payload = objectMapper.readValue(captor.getValue().getBody(), EmailDTO.class);
        assertThat(payload.getUsername()).isEqualTo("user@example.com");
        assertThat(payload.getUserID()).isNull();
    }

    @Test
    void sendsRemovalWithoutButtonUrl() throws Exception {
        UUID userId = UUID.randomUUID();
        notifier(true).sendRemoval("user@example.com", "Ana", userId, "Dono", "Conta");

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(eq(""), eq("default.notifications"), captor.capture());

        EmailDTO payload = objectMapper.readValue(captor.getValue().getBody(), EmailDTO.class);
        assertThat(payload.getEmailType()).isEqualTo(EmailType.FINANCES_ACCOUNT_REMOVED);
        assertThat(payload.getBtnURL()).isNull();
        assertThat(payload.getVariables()).containsEntry("owner", "Dono").containsEntry("account", "Conta");
    }

    @Test
    void swallowsBrokerFailures() {
        doThrow(new AmqpException("broker down")).when(amqpAdmin).declareQueue(any(Queue.class));

        assertThatCode(() -> notifier(true).sendInvite("user@example.com", "Ana", UUID.randomUUID(),
                "Dono", "Conta", "token-3")).doesNotThrowAnyException();

        verify(rabbitTemplate, never()).send(any(String.class), any(String.class), any(Message.class));
    }

    @Test
    void swallowsSerializationFailures() throws Exception {
        ObjectMapper failingMapper = org.mockito.Mockito.mock(ObjectMapper.class);
        AccountInviteNotifier failingNotifier = new AccountInviteNotifier(rabbitTemplate, amqpAdmin,
                failingMapper, true, "default.notifications", "https://app.example.com", "/invite=");
        when(failingMapper.writeValueAsBytes(any())).thenThrow(new RuntimeException("json error"));

        assertThatCode(() -> failingNotifier.sendInvite("user@example.com", "Ana", UUID.randomUUID(),
                "Dono", "Conta", "token-4")).doesNotThrowAnyException();

        verify(rabbitTemplate, never()).send(any(String.class), any(String.class), any(Message.class));
    }
}
