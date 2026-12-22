package com.edu.silva.notifications.services;

import com.edu.silva.notifications.domain.dtos.EmailResponseDTO;
import com.edu.silva.notifications.domain.entities.Email;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import com.edu.silva.notifications.repositories.EmailRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailQueryServiceTest {

    @Mock
    private EmailRepository emailRepository;

    @InjectMocks
    private EmailQueryService service;

    @Test
    void shouldListEmailsNewestFirstMappedToResponse() {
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
        email.setStatus(StatusEmail.SENT);

        Page<Email> page = new PageImpl<>(List.of(email), PageRequest.of(1, 5), 6);
        when(emailRepository.findAll(any(Pageable.class))).thenReturn(page);

        Page<EmailResponseDTO> result = service.list(1, 5);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(emailRepository).findAll(captor.capture());
        Pageable pageable = captor.getValue();
        assertThat(pageable.getPageNumber()).isEqualTo(1);
        assertThat(pageable.getPageSize()).isEqualTo(5);
        Sort.Order order = pageable.getSort().getOrderFor("sentDate");
        assertThat(order).isNotNull();
        assertThat(order.getDirection()).isEqualTo(Sort.Direction.DESC);

        assertThat(result.getTotalElements()).isEqualTo(6);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(5);
        assertThat(result.getContent()).hasSize(1);
        EmailResponseDTO dto = result.getContent().getFirst();
        assertThat(dto.id()).isEqualTo(id);
        assertThat(dto.userID()).isEqualTo(userId);
        assertThat(dto.emailFrom()).isEqualTo("no-reply@example.com");
        assertThat(dto.emailTo()).isEqualTo("user@example.com");
        assertThat(dto.subject()).isEqualTo("Assunto");
        assertThat(dto.sentDate()).isEqualTo(sentDate);
        assertThat(dto.status()).isEqualTo(StatusEmail.SENT);
    }

    @Test
    void shouldReturnEmptyPageWhenThereAreNoEmails() {
        when(emailRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

        Page<EmailResponseDTO> result = service.list(0, 10);

        assertThat(result).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }
}
