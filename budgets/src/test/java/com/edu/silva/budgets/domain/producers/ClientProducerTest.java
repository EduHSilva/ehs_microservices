package com.edu.silva.budgets.domain.producers;

import com.edu.silva.common.dtos.EmailDTO;
import com.edu.silva.budgets.domain.entities.Client;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ClientProducerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private ClientProducer producer;
    private Client client;

    @BeforeEach
    void setUp() {
        producer = new ClientProducer(rabbitTemplate);
        ReflectionTestUtils.setField(producer, "routingKey", "email.queue");
        ReflectionTestUtils.setField(producer, "url", "https://app.example.com");

        client = new Client();
        client.setId(UUID.randomUUID());
        client.setName("Cliente");
        client.setEmail("cliente@example.com");
    }

    @Test
    void shouldPublishEmailMessageForNewClient() {
        producer.publishMessageEmail(client);

        ArgumentCaptor<EmailDTO> captor = ArgumentCaptor.forClass(EmailDTO.class);
        verify(rabbitTemplate).convertAndSend(eq(""), eq("email.queue"), captor.capture());
        EmailDTO sent = captor.getValue();
        assertThat(sent.getEmailTo()).isEqualTo("cliente@example.com");
        assertThat(sent.getUserID()).isEqualTo(client.getId());
        assertThat(sent.getUsername()).isEqualTo("Cliente");
        assertThat(sent.getLocaleTag()).isEqualTo("pt-BR");
    }
}
