package com.edu.silva.notifications.controllers;

import com.edu.silva.notifications.domain.dtos.QueueStatsDTO;
import com.edu.silva.notifications.services.QueueStatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.time.LocalDateTime;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QueueStatsControllerTest {

    private RestTestClient client;

    @Mock
    private QueueStatsService service;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new QueueStatsController(service)).build();
    }

    @Test
    void shouldReturnQueueStats() {
        QueueStatsDTO dto = new QueueStatsDTO(
                "email.queue",
                5,
                1,
                10,
                2,
                LocalDateTime.of(2025, 1, 2, 3, 4, 5),
                "m***@example.com"
        );
        when(service.stats()).thenReturn(dto);

        client.get()
                .uri("/admin/queue-stats")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Email queue statistics successfully retrieved")
                .jsonPath("$.data.queue").isEqualTo("email.queue")
                .jsonPath("$.data.readyMessages").isEqualTo(5)
                .jsonPath("$.data.consumers").isEqualTo(1)
                .jsonPath("$.data.sent").isEqualTo(10)
                .jsonPath("$.data.errors").isEqualTo(2)
                .jsonPath("$.data.lastErrorTo").isEqualTo("m***@example.com")
                .jsonPath("$.data.lastErrorAt").isNotEmpty();

        verify(service).stats();
    }
}
