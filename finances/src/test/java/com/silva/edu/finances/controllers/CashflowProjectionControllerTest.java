package com.silva.edu.finances.controllers;

import com.silva.edu.finances.domain.DashboardHorizon;
import com.silva.edu.finances.domain.dtos.response.CashflowProjectionResponse;
import com.silva.edu.finances.infra.exceptions.GlobalExceptionsHandler;
import com.silva.edu.finances.services.CashflowProjectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CashflowProjectionControllerTest {

    @Mock
    private CashflowProjectionService service;

    private RestTestClient client;

    @BeforeEach
    void setUp() {
        client = RestTestClient.bindToController(new CashflowProjectionController(service))
                .configureServer(builder -> builder.setControllerAdvice(new GlobalExceptionsHandler()))
                .build();
    }

    private CashflowProjectionResponse response(int horizonDays) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        return new CashflowProjectionResponse("ACC-1", horizonDays, Instant.parse("2026-11-10T12:00:00Z"),
                BigDecimal.valueOf(100), BigDecimal.valueOf(100), "LOW", List.of("assumption"),
                List.of(new CashflowProjectionResponse.Point(today, BigDecimal.valueOf(100),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)),
                List.of());
    }

    @Test
    void projectsWithDefaultHorizon() {
        when(service.project("ACC-1", 90)).thenReturn(response(90));

        client.get().uri("/dashboard/projection?accountId=ACC-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Cashflow projection calculated")
                .jsonPath("$.data.accountId").isEqualTo("ACC-1")
                .jsonPath("$.data.horizonDays").isEqualTo(90);

        verify(service).project("ACC-1", 90);
    }

    @Test
    void projectsWithExplicitDays() {
        when(service.project("ACC-1", 30)).thenReturn(response(30));

        client.get().uri("/dashboard/projection?accountId=ACC-1&days=30")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.horizonDays").isEqualTo(30);

        verify(service).project("ACC-1", 30);
    }

    @Test
    void projectsUsingMonthHorizon() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        YearMonth month = YearMonth.from(today).plusMonths(1);
        int expectedHorizon = DashboardHorizon.daysUntilEndOfMonth(month.toString(), today);
        when(service.project("ACC-1", expectedHorizon)).thenReturn(response(expectedHorizon));

        client.get().uri("/dashboard/projection?accountId=ACC-1&month=" + month)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.horizonDays").isEqualTo(expectedHorizon);

        verify(service).project("ACC-1", expectedHorizon);
    }

    @Test
    void rejectsInvalidMonth() {
        client.get().uri("/dashboard/projection?accountId=ACC-1&month=invalid")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Invalid request");
    }
}
