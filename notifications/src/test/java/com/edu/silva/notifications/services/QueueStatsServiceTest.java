package com.edu.silva.notifications.services;

import com.edu.silva.notifications.domain.dtos.QueueStatsDTO;
import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import com.edu.silva.notifications.repositories.EmailRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueueStatsServiceTest {

    @Mock
    private AmqpAdmin amqpAdmin;
    @Mock
    private EmailRepository emailRepository;

    @InjectMocks
    private QueueStatsService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "queueName", "email.queue");
    }

    private Properties properties(Object messages, Object consumers) {
        Properties properties = new Properties();
        if (messages != null) {
            properties.put("MESSAGE_COUNT", messages);
        }
        if (consumers != null) {
            properties.put("CONSUMER_COUNT", consumers);
        }
        return properties;
    }

    @Test
    void shouldReturnQueueStatsAndMaskLastErrorEmail() {
        LocalDateTime errorDate = LocalDateTime.of(2025, 2, 3, 4, 5, 6);
        Email lastError = new Email();
        lastError.setEmailTo("maria.silva@example.com");
        lastError.setSentDate(errorDate);

        when(amqpAdmin.getQueueProperties("email.queue")).thenReturn(properties(7L, 2));
        when(emailRepository.countByStatus(StatusEmail.SENT)).thenReturn(15L);
        when(emailRepository.countByStatus(StatusEmail.ERROR)).thenReturn(3L);
        when(emailRepository.findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR))
                .thenReturn(Optional.of(lastError));

        QueueStatsDTO dto = service.stats();

        assertThat(dto.queue()).isEqualTo("email.queue");
        assertThat(dto.readyMessages()).isEqualTo(7);
        assertThat(dto.consumers()).isEqualTo(2);
        assertThat(dto.sent()).isEqualTo(15);
        assertThat(dto.errors()).isEqualTo(3);
        assertThat(dto.lastErrorAt()).isEqualTo(errorDate);
        assertThat(dto.lastErrorTo()).isEqualTo("m***@example.com");

        verify(amqpAdmin).getQueueProperties("email.queue");
        verify(emailRepository).countByStatus(StatusEmail.SENT);
        verify(emailRepository).countByStatus(StatusEmail.ERROR);
        verify(emailRepository).findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR);
    }

    @Test
    void shouldUseZeroWhenQueuePropertiesAreNull() {
        when(amqpAdmin.getQueueProperties("email.queue")).thenReturn(null);
        when(emailRepository.findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR))
                .thenReturn(Optional.empty());

        QueueStatsDTO dto = service.stats();

        assertThat(dto.readyMessages()).isZero();
        assertThat(dto.consumers()).isZero();
        assertThat(dto.lastErrorAt()).isNull();
        assertThat(dto.lastErrorTo()).isNull();
    }

    @Test
    void shouldUseZeroForNonNumericQueueProperties() {
        when(amqpAdmin.getQueueProperties("email.queue")).thenReturn(properties("not-a-number", null));
        when(emailRepository.findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR))
                .thenReturn(Optional.empty());

        QueueStatsDTO dto = service.stats();

        assertThat(dto.readyMessages()).isZero();
        assertThat(dto.consumers()).isZero();
    }

    @Test
    void shouldFallbackToZeroWhenReadingQueuePropertiesFails() {
        when(amqpAdmin.getQueueProperties("email.queue")).thenThrow(new RuntimeException("rabbit down"));
        when(emailRepository.findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR))
                .thenReturn(Optional.empty());

        QueueStatsDTO dto = service.stats();

        assertThat(dto.queue()).isEqualTo("email.queue");
        assertThat(dto.readyMessages()).isZero();
        assertThat(dto.consumers()).isZero();
        verify(emailRepository).countByStatus(StatusEmail.SENT);
        verify(emailRepository).countByStatus(StatusEmail.ERROR);
    }

    static Stream<Arguments> emailMaskCases() {
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("", null),
                Arguments.of("   ", null),
                Arguments.of("sem-arroba", "***"),
                Arguments.of("@example.com", "***"),
                Arguments.of("a@example.com", "a***@example.com"),
                Arguments.of("maria@example.com", "m***@example.com")
        );
    }

    @ParameterizedTest
    @MethodSource("emailMaskCases")
    void shouldMaskLastErrorEmail(String emailTo, String expectedMask) {
        Email lastError = new Email();
        lastError.setEmailTo(emailTo);
        when(emailRepository.findFirstByStatusOrderBySentDateDesc(StatusEmail.ERROR))
                .thenReturn(Optional.of(lastError));

        QueueStatsDTO dto = service.stats();

        assertThat(dto.lastErrorTo()).isEqualTo(expectedMask);
    }
}
