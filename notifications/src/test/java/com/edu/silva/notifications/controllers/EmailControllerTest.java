package com.edu.silva.notifications.controllers;

import com.edu.silva.notifications.domain.dtos.EmailResponseDTO;
import com.edu.silva.notifications.domain.enums.StatusEmail;
import com.edu.silva.notifications.services.EmailQueryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailControllerTest {

    private RestTestClient client;

    @Mock
    private EmailQueryService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new EmailController(service)).build();
    }

    private EmailResponseDTO emailDto() {
        return new EmailResponseDTO(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "no-reply@example.com",
                "user@example.com",
                "Assunto",
                LocalDateTime.of(2025, 1, 2, 3, 4, 5),
                StatusEmail.SENT
        );
    }

    @Test
    void shouldListEmailsWithDefaultPagination() {
        Page<EmailResponseDTO> page =
                new PageImpl<>(List.of(emailDto()), PageRequest.of(0, 10), 1);
        when(service.list(0, 10)).thenReturn(page);

        client.get()
                .uri("/admin/emails")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Emails successfully retrieved")
                .jsonPath("$.data.total").isEqualTo(1)
                .jsonPath("$.data.page").isEqualTo(0)
                .jsonPath("$.data.size").isEqualTo(10)
                .jsonPath("$.data.items[0].emailTo").isEqualTo("user@example.com")
                .jsonPath("$.data.items[0].subject").isEqualTo("Assunto")
                .jsonPath("$.data.items[0].status").isEqualTo("SENT")
                .jsonPath("$.links.self").isEqualTo("/admin/emails?page=0&size=10");

        verify(service).list(0, 10);
    }

    @ParameterizedTest
    @CsvSource({
            "-3, 0, 0, 1",
            "-1, -10, 0, 1",
            "0, 1, 0, 1",
            "4, 100, 4, 100",
            "4, 101, 4, 100",
            "2, 50, 2, 50"
    })
    void shouldClampPageAndSize(int page, int size, int expectedPage, int expectedSize) {
        when(service.list(anyInt(), anyInt())).thenAnswer(invocation -> {
            int requestedPage = invocation.getArgument(0);
            int requestedSize = invocation.getArgument(1);
            return new PageImpl<>(
                    List.of(emailDto()),
                    PageRequest.of(requestedPage, requestedSize),
                    1
            );
        });

        client.get()
                .uri("/admin/emails?page=" + page + "&size=" + size)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.page").isEqualTo(expectedPage)
                .jsonPath("$.data.size").isEqualTo(expectedSize);

        verify(service).list(expectedPage, expectedSize);
    }
}
