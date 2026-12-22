package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.dtos.response.AssistantSnapshotResponse;
import com.silva.edu.finances.domain.dtos.response.AssistantTransactionsResponse;
import com.silva.edu.finances.domain.dtos.response.DashboardReportResponse;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.AssistantContextService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalAssistantControllerTest {

    @Mock
    private AssistantContextService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        InternalAssistantController controller = new InternalAssistantController(service);
        ReflectionTestUtils.setField(controller, "internalToken", "secret-token");
        client = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private AssistantSnapshotResponse snapshot() {
        return new AssistantSnapshotResponse(Instant.parse("2026-11-10T12:00:00Z"), "2026-11",
                new AssistantSnapshotResponse.Account("ACC-1", "Conta", "PF", "BRL", "OWNER", BigDecimal.TEN),
                null, null, null, null, List.of(), List.of(), List.of(), null, List.of(), List.of(), List.of());
    }

    @Test
    void returnsSnapshotWithValidToken() {
        when(service.snapshot("ACC-1", "2026-11")).thenReturn(snapshot());

        client.get().uri("/internal/assistant/snapshot?accountId=ACC-1&month=2026-11")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Assistant snapshot retrieved")
                .jsonPath("$.data.month").isEqualTo("2026-11")
                .jsonPath("$.data.account.name").isEqualTo("Conta");

        verify(service).snapshot("ACC-1", "2026-11");
    }

    @Test
    void returnsSnapshotWithoutMonth() {
        when(service.snapshot(eq("ACC-1"), isNull())).thenReturn(snapshot());

        client.get().uri("/internal/assistant/snapshot?accountId=ACC-1")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Assistant snapshot retrieved");

        verify(service).snapshot(eq("ACC-1"), isNull());
    }

    @Test
    void rejectsSnapshotWithInvalidToken() {
        client.get().uri("/internal/assistant/snapshot?accountId=ACC-1")
                .header("X-Internal-Token", "wrong-token")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid internal token");

        verify(service, never()).snapshot(any(), any());
    }

    @Test
    void rejectsWhenInternalTokenIsNotConfigured() {
        InternalAssistantController controller = new InternalAssistantController(service);
        RestTestClient unconfigured = RestTestClient.bindToController(controller)
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();

        unconfigured.get().uri("/internal/assistant/snapshot?accountId=ACC-1")
                .header("X-Internal-Token", "anything")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid internal token");
    }

    @Test
    void returnsTransactions() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        when(service.transactions("ACC-1", from, to, "mercado", 25)).thenReturn(
                new AssistantTransactionsResponse("ACC-1", from, to, BigDecimal.TEN, BigDecimal.ONE,
                        BigDecimal.valueOf(9), 1, List.of()));

        client.get().uri("/internal/assistant/transactions?accountId=ACC-1&from=2026-11-01&to=2026-11-30&category=mercado&limit=25")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Assistant transactions retrieved")
                .jsonPath("$.data.count").isEqualTo(1)
                .jsonPath("$.data.net").isEqualTo(9);

        verify(service).transactions("ACC-1", from, to, "mercado", 25);
    }

    @Test
    void rejectsTransactionsWithInvalidToken() {
        client.get().uri("/internal/assistant/transactions?accountId=ACC-1&from=2026-11-01&to=2026-11-30")
                .header("X-Internal-Token", "wrong")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    void returnsReports() {
        when(service.reports("ACC-1", 6)).thenReturn(new DashboardReportResponse("ACC-1", 6,
                Instant.parse("2026-11-10T12:00:00Z"), "2026-06", "2026-11", null, List.of(), List.of()));

        client.get().uri("/internal/assistant/reports?accountId=ACC-1")
                .header("X-Internal-Token", "secret-token")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Assistant reports retrieved")
                .jsonPath("$.data.months").isEqualTo(6);

        verify(service).reports("ACC-1", 6);
    }

    @Test
    void rejectsReportsWithInvalidToken() {
        client.get().uri("/internal/assistant/reports?accountId=ACC-1")
                .header("X-Internal-Token", "wrong")
                .exchange()
                .expectStatus().isForbidden();
    }
}
