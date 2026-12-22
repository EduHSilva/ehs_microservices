package com.edu.silva.users.unit.producers;

import com.edu.silva.common.dtos.EmailDTO;
import com.edu.silva.common.enums.EmailType;
import com.edu.silva.users.domain.entities.User;
import com.edu.silva.users.domain.producers.UserProducer;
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
class UserProducerTest {

    @Mock
    private RabbitTemplate rabbitTemplate;

    private UserProducer producer;
    private User user;

    @BeforeEach
    void setUp() {
        producer = new UserProducer(rabbitTemplate);
        ReflectionTestUtils.setField(producer, "routingKey", "email.queue");
        ReflectionTestUtils.setField(producer, "url", "https://app.example.com");
        ReflectionTestUtils.setField(producer, "appAccessPath", "/user/app-access");
        ReflectionTestUtils.setField(producer, "passwordResetPath", "/user/reset-password");
        user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("edu");
        user.setEmail("edu@example.com");
    }

    @Test
    void shouldPublishNewUserEmail() {
        producer.publishMessageEmail(user);

        EmailDTO sent = capture();
        assertThat(sent.getEmailType()).isEqualTo(EmailType.NEW_USER);
        assertThat(sent.getEmailTo()).isEqualTo("edu@example.com");
        assertThat(sent.getUserID()).isEqualTo(user.getId());
        assertThat(sent.getUsername()).isEqualTo("edu");
        assertThat(sent.getLocaleTag()).isEqualTo("pt-BR");
        assertThat(sent.getBtnURL()).isEqualTo("https://app.example.com/user/confirm/" + user.getId());
    }

    @Test
    void shouldPublishAppAccessEmailWithVariables() {
        producer.publishAppAccessEmail(user, "FINANCES", "FINANCES", "tok");

        EmailDTO sent = capture();
        assertThat(sent.getEmailType()).isEqualTo(EmailType.APP_ACCESS);
        assertThat(sent.getBtnURL()).isEqualTo("https://app.example.com/user/app-access?token=tok");
        assertThat(sent.getVariables()).containsEntry("app", "FINANCES").containsEntry("role", "FINANCES");
    }

    @Test
    void shouldPublishPasswordResetEmail() {
        producer.publishPasswordResetEmail(user, "reset-token");

        EmailDTO sent = capture();
        assertThat(sent.getEmailType()).isEqualTo(EmailType.PASSWORD_RESET);
        assertThat(sent.getBtnURL()).isEqualTo("https://app.example.com/user/reset-password?token=reset-token");
    }

    private EmailDTO capture() {
        ArgumentCaptor<EmailDTO> captor = ArgumentCaptor.forClass(EmailDTO.class);
        verify(rabbitTemplate).convertAndSend(eq(""), eq("email.queue"), captor.capture());
        return captor.getValue();
    }
}
